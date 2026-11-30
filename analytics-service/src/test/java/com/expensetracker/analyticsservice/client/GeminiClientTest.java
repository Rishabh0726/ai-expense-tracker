package com.expensetracker.analyticsservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expensetracker.analyticsservice.config.GeminiProperties;
import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.ExpenseCategory;
import com.expensetracker.analyticsservice.dto.FinancialInsightInput;
import com.expensetracker.analyticsservice.dto.GeminiInsightResult;
import com.expensetracker.analyticsservice.dto.SpendingDirection;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

class GeminiClientTest {

    private static final String BASE_URL = "https://generativelanguage.googleapis.com";
    private static final String MODEL = "gemini-3.8-flash";
    private static final String API_KEY = "synthetic-gemini-api-key-test-12345";

    private MockRestServiceServer mockServer;
    private GeminiClient client;
    private JsonMapper jsonMapper;
    private FinancialInsightInput sampleInput;
    private GeminiProperties properties;

    @BeforeEach
    void setUp() {
        jsonMapper = JsonMapper.builder().build();
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        properties = new GeminiProperties(
                BASE_URL,
                MODEL,
                API_KEY,
                Duration.ofSeconds(3),
                Duration.ofSeconds(20)
        );

        client = GeminiClient.createForTesting(restClient, properties, jsonMapper);

        sampleInput = new FinancialInsightInput(
                "2026-03",
                "INR",
                new BigDecimal("4000.00"),
                3,
                new BigDecimal("266.67"),
                ExpenseCategory.FOOD,
                new BigDecimal("3000.00"),
                List.of(
                        new CategoryBreakdownResponse(ExpenseCategory.FOOD, new BigDecimal("3000.00"), 2, new BigDecimal("75.00")),
                        new CategoryBreakdownResponse(ExpenseCategory.TRANSPORT, new BigDecimal("1000.00"), 1, new BigDecimal("25.00"))
                ),
                "2026-02",
                new BigDecimal("2000.00"),
                new BigDecimal("2000.00"),
                new BigDecimal("100.00"),
                SpendingDirection.INCREASED,
                true
        );
    }

    private String createValidGeminiResponse(String insightText, List<String> recommendations, String finishReason) {
        try {
            Map<String, Object> innerObj = Map.of(
                    "insightText", insightText,
                    "recommendations", recommendations
            );
            String innerJson = jsonMapper.writeValueAsString(innerObj);

            Map<String, Object> outerObj = Map.of(
                    "candidates", List.of(
                            Map.of(
                                    "content", Map.of(
                                            "parts", List.of(
                                                    Map.of("text", innerJson)
                                            )
                                    ),
                                    "finishReason", finishReason
                            )
                    )
            );
            return jsonMapper.writeValueAsString(outerObj);
        } catch (Exception ex) {
            throw new RuntimeException("Failed to construct mock Gemini response", ex);
        }
    }

    // ==========================================
    // 1. Request Construction & Headers
    // ==========================================

    @Test
    @DisplayName("Request: Correct model endpoint, x-goog-api-key, and structured output config")
    void generateInsight_correctRequestConstruction() {
        String responseJson = createValidGeminiResponse("Great spending habits.", List.of("Keep saving."), "STOP");

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", API_KEY))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.insightText.type").value("STRING"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.recommendations.type").value("ARRAY"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value(org.hamcrest.Matchers.containsString("4000.00")))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        GeminiInsightResult result = client.generateInsight(sampleInput);

        assertThat(result.insightText()).isEqualTo("Great spending habits.");
        assertThat(result.recommendations()).containsExactly("Keep saving.");
        mockServer.verify();
    }

    @Test
    @DisplayName("Request: Aggregate-only input does not leak personal identifiers or secrets")
    void generateInsight_aggregateOnlyInput_noSensitiveData() {
        String responseJson = createValidGeminiResponse("Food took 75% of spending.", List.of("Budget for groceries."), "STOP");

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("userId"))))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("jwt"))))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret"))))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        client.generateInsight(sampleInput);
        mockServer.verify();
    }

    // ==========================================
    // 2. Configuration & API Key Checks
    // ==========================================

    @Test
    @DisplayName("Config: Missing or blank API key prevents network request and throws 503")
    void generateInsight_blankApiKey_throwsServiceUnavailable() {
        GeminiProperties noKeyProps = new GeminiProperties(BASE_URL, MODEL, "   ", Duration.ofSeconds(3), Duration.ofSeconds(20));
        GeminiClient noKeyClient = GeminiClient.createForTesting(RestClient.builder().baseUrl(BASE_URL).build(), noKeyProps, jsonMapper);

        assertThatThrownBy(() -> noKeyClient.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("missing or unconfigured API key");
    }

    @Test
    @DisplayName("Config: Placeholder API key prevents network request and throws 503")
    void generateInsight_placeholderApiKey_throwsServiceUnavailable() {
        GeminiProperties placeholderProps = new GeminiProperties(BASE_URL, MODEL, "your_gemini_api_key_here", Duration.ofSeconds(3), Duration.ofSeconds(20));
        GeminiClient placeholderClient = GeminiClient.createForTesting(RestClient.builder().baseUrl(BASE_URL).build(), placeholderProps, jsonMapper);

        assertThatThrownBy(() -> placeholderClient.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("missing or unconfigured API key");
    }

    @Test
    @DisplayName("Config: Known change_me_your_gemini_api_key placeholder prevents network request and throws 503")
    void generateInsight_changeMePlaceholderApiKey_throwsServiceUnavailable() {
        GeminiProperties placeholderProps = new GeminiProperties(BASE_URL, MODEL, "change_me_your_gemini_api_key", Duration.ofSeconds(3), Duration.ofSeconds(20));
        GeminiClient placeholderClient = GeminiClient.createForTesting(RestClient.builder().baseUrl(BASE_URL).build(), placeholderProps, jsonMapper);

        assertThatThrownBy(() -> placeholderClient.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("missing or unconfigured API key");
    }

    @Test
    @DisplayName("Input: Null input throws InvalidRequestException")
    void generateInsight_nullInput_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.generateInsight(null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Financial insight input must not be null");
    }

    // ==========================================
    // 3. Response Parsing & Validation
    // ==========================================

    @Test
    @DisplayName("Response: Missing candidates array throws ServiceUnavailableException")
    void generateInsight_missingCandidates_throwsServiceUnavailable() {
        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess("{\"candidates\": []}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI provider returned no generation candidates");
        mockServer.verify();
    }

    @Test
    @DisplayName("Response: Blocked prompt feedback throws ServiceUnavailableException")
    void generateInsight_blockedPrompt_throwsServiceUnavailable() {
        String blockedJson = "{\"promptFeedback\": {\"blockReason\": \"SAFETY\"}}";

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(blockedJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("blocked by safety policy");
        mockServer.verify();
    }

    @Test
    @DisplayName("Response: Abnormal finishReason throws ServiceUnavailableException")
    void generateInsight_abnormalFinishReason_throwsServiceUnavailable() {
        String abnormalJson = createValidGeminiResponse("Incomplete thought", List.of("Rec 1"), "MAX_TOKENS");

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(abnormalJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("candidate terminated abnormally: MAX_TOKENS");
        mockServer.verify();
    }

    @Test
    @DisplayName("Response: Malformed structured JSON throws ServiceUnavailableException")
    void generateInsight_malformedStructuredJson_throwsServiceUnavailable() {
        String malformedJson = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "{not-valid-json"
                          }
                        ]
                      },
                      "finishReason": "STOP"
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(malformedJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Failed to parse structured AI output");
        mockServer.verify();
    }

    @Test
    @DisplayName("Response: Blank insightText throws ServiceUnavailableException")
    void generateInsight_blankInsightText_throwsServiceUnavailable() {
        String responseJson = createValidGeminiResponse("   ", List.of("Rec 1"), "STOP");

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI output missing or empty insightText");
        mockServer.verify();
    }

    @Test
    @DisplayName("Response: Empty recommendations array throws ServiceUnavailableException")
    void generateInsight_emptyRecommendations_throwsServiceUnavailable() {
        String responseJson = createValidGeminiResponse("Insight text", Collections.emptyList(), "STOP");

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI recommendations count must be between 1 and 5");
        mockServer.verify();
    }

    @Test
    @DisplayName("Response: More than 5 recommendations throws ServiceUnavailableException")
    void generateInsight_moreThanFiveRecommendations_throwsServiceUnavailable() {
        List<String> sixRecs = List.of("R1", "R2", "R3", "R4", "R5", "R6");
        String responseJson = createValidGeminiResponse("Insight text", sixRecs, "STOP");

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI recommendations count must be between 1 and 5");
        mockServer.verify();
    }

    // ==========================================
    // 4. Downstream Failure Handling
    // ==========================================

    @Test
    @DisplayName("Downstream: Provider HTTP 400 maps to ServiceUnavailableException")
    void generateInsight_provider400_throwsServiceUnavailable() {
        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withBadRequest());

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation provider error: status 400");
        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream: Provider HTTP 429 maps to ServiceUnavailableException")
    void generateInsight_provider429_throwsServiceUnavailable() {
        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withRawStatus(429));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation provider error: status 429");
        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream: Provider HTTP 500 maps to ServiceUnavailableException")
    void generateInsight_provider500_throwsServiceUnavailable() {
        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation service temporarily unavailable: status 500");
        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream: Network connection failure maps to ServiceUnavailableException")
    void generateInsight_networkFailure_throwsServiceUnavailable() {
        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation network failure");
        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream: Read timeout maps to ServiceUnavailableException")
    void generateInsight_readTimeout_throwsServiceUnavailable() {
        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation network failure");
        mockServer.verify();
    }

    // ==========================================
    // 5. Day 3E Regression: Thought Parts & Type Validation
    // ==========================================

    @Test
    @DisplayName("Response: Candidate with thought part skips thought and parses final structured text part")
    void generateInsight_candidateWithThoughtContent_extractsFinalTextPart() throws Exception {
        Map<String, Object> innerObj = Map.of(
                "insightText", "Disciplined spending.",
                "recommendations", List.of("Invest surplus funds.")
        );
        String innerJson = jsonMapper.writeValueAsString(innerObj);

        Map<String, Object> outerObj = Map.of(
                "candidates", List.of(
                        Map.of(
                                "content", Map.of(
                                        "parts", List.of(
                                                Map.of("thought", true, "text", "Thinking process: user spent INR 4000..."),
                                                Map.of("text", innerJson)
                                        )
                                ),
                                "finishReason", "STOP"
                        )
                )
        );
        String responseWithThought = jsonMapper.writeValueAsString(outerObj);

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(responseWithThought, MediaType.APPLICATION_JSON));

        GeminiInsightResult result = client.generateInsight(sampleInput);

        assertThat(result.insightText()).isEqualTo("Disciplined spending.");
        assertThat(result.recommendations()).containsExactly("Invest surplus funds.");
        mockServer.verify();
    }

    @Test
    @DisplayName("Validation: Non-textual insightText (e.g. numeric) throws ServiceUnavailableException")
    void generateInsight_nonTextualInsightText_throwsServiceUnavailable() throws Exception {
        String nonTextualJson = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "{\\"insightText\\": 12345, \\"recommendations\\": [\\"Rec 1\\"]}"
                          }
                        ]
                      },
                      "finishReason": "STOP"
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(nonTextualJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI output missing or empty insightText");
        mockServer.verify();
    }

    @Test
    @DisplayName("Validation: Non-textual recommendation item throws ServiceUnavailableException")
    void generateInsight_nonTextualRecommendationItem_throwsServiceUnavailable() throws Exception {
        String nonTextualRecJson = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "{\\"insightText\\": \\"Valid insight\\", \\"recommendations\\": [123]}"
                          }
                        ]
                      },
                      "finishReason": "STOP"
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(nonTextualRecJson, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI recommendation contains null or blank item");
        mockServer.verify();
    }

    // ==========================================
    // 6. Day 3F.3.3: Content-Type & Extraction Diagnosis
    // ==========================================

    @Test
    @DisplayName("Extraction: Valid Gemini response with application/octet-stream content-type succeeds")
    void generateInsight_octetStreamContentType_succeedsAndParses() throws Exception {
        Map<String, Object> structuredJson = Map.of(
                "insightText", "Your spending in November was primarily on groceries.",
                "recommendations", List.of("Plan weekly meals to reduce food costs.")
        );
        String structuredText = jsonMapper.writeValueAsString(structuredJson);
        String envelopeJson = jsonMapper.writeValueAsString(Map.of(
                "candidates", List.of(
                        Map.of(
                                "content", Map.of("parts", List.of(Map.of("text", structuredText))),
                                "finishReason", "STOP"
                        )
                )
        ));

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(envelopeJson, MediaType.APPLICATION_OCTET_STREAM));

        GeminiInsightResult result = client.generateInsight(sampleInput);

        assertThat(result).isNotNull();
        assertThat(result.insightText()).isEqualTo("Your spending in November was primarily on groceries.");
        assertThat(result.recommendations()).containsExactly("Plan weekly meals to reduce food costs.");
        mockServer.verify();
    }

    @Test
    @DisplayName("Extraction: Valid Gemini response with Unicode characters parses successfully")
    void generateInsight_unicodePayload_extractsAndParsesSuccessfully() throws Exception {
        Map<String, Object> structuredJson = Map.of(
                "insightText", "Total expenditure: ₹10,000.00 across all categories (बजट).",
                "recommendations", List.of("Save ₹500 on utility bills.")
        );
        String structuredText = jsonMapper.writeValueAsString(structuredJson);
        String envelopeJson = jsonMapper.writeValueAsString(Map.of(
                "candidates", List.of(
                        Map.of(
                                "content", Map.of("parts", List.of(Map.of("text", structuredText))),
                                "finishReason", "STOP"
                        )
                )
        ));

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"))
                .andRespond(withSuccess(envelopeJson, MediaType.APPLICATION_JSON));

        GeminiInsightResult result = client.generateInsight(sampleInput);

        assertThat(result).isNotNull();
        assertThat(result.insightText()).contains("₹10,000.00", "बजट");
        assertThat(result.recommendations()).containsExactly("Save ₹500 on utility bills.");
        mockServer.verify();
    }

    @Test
    @DisplayName("Extraction: RestClient throwing RestClientException with SocketTimeoutException root cause is classified as read timeout")
    void generateInsight_socketTimeoutWrappedInRestClientException_classifiedAsTimeout() {
        RestClient mockRestClient = org.mockito.Mockito.mock(RestClient.class);
        org.mockito.Mockito.when(mockRestClient.post()).thenThrow(
                new RestClientException(
                        "Error while extracting response for type [java.lang.String] and content type [application/octet-stream]",
                        new SocketTimeoutException("Read timed out")
                )
        );
        GeminiClient customClient = GeminiClient.createForTesting(mockRestClient, properties, jsonMapper);

        assertThatThrownBy(() -> customClient.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation network failure: read timed out");
    }

    @Test
    @DisplayName("Extraction: RestClient throwing RestClientException without timeout is classified as client error")
    void generateInsight_pureRestClientExceptionWithoutTimeout_classifiedAsClientError() {
        RestClient mockRestClient = org.mockito.Mockito.mock(RestClient.class);
        org.mockito.Mockito.when(mockRestClient.post()).thenThrow(
                new RestClientException("No suitable message converter found")
        );
        GeminiClient customClient = GeminiClient.createForTesting(mockRestClient, properties, jsonMapper);

        assertThatThrownBy(() -> customClient.generateInsight(sampleInput))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("AI insight generation client error");
    }

    @Test
    @DisplayName("Diagnostics: classifyException accurately categorizes failure types")
    void classifyException_correctlyIdentifiesCategories() {
        assertThat(GeminiClient.classifyException(new SocketTimeoutException("Read timed out"))).isEqualTo("READ_TIMEOUT");
        assertThat(GeminiClient.classifyException(new RestClientException("wrapper", new SocketTimeoutException("Read timed out")))).isEqualTo("READ_TIMEOUT");
        assertThat(GeminiClient.classifyException(new RestClientException("I/O error: connection timed out"))).isEqualTo("READ_TIMEOUT");
        assertThat(GeminiClient.classifyException(new ConnectException("Connection refused"))).isEqualTo("CONNECTION_FAILURE");
        assertThat(GeminiClient.classifyException(new RestClientException("wrapper", new ConnectException("Connection refused")))).isEqualTo("CONNECTION_FAILURE");
        assertThat(GeminiClient.classifyException(new RestClientException("No suitable message converter for content type [image/png]"))).isEqualTo("RESPONSE_EXTRACTION_FAILURE");
        assertThat(GeminiClient.classifyException(new RestClientException("Generic client failure"))).isEqualTo("CLIENT_ERROR");
    }
}
