package com.expensetracker.splittingservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expensetracker.splittingservice.exception.BadGatewayException;
import com.expensetracker.splittingservice.exception.InvalidRequestException;
import com.expensetracker.splittingservice.exception.ResourceNotFoundException;
import com.expensetracker.splittingservice.exception.ServiceUnavailableException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class UserServiceClientTest {

    private static final String BASE_URL = "http://user-service:8081";
    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String JWT_TOKEN = "synthetic.jwt.token";

    private MockRestServiceServer mockServer;
    private UserServiceClient client;
    private Jwt jwt;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        client = new UserServiceClient(restClient, Duration.ofSeconds(2), Duration.ofSeconds(3));

        jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn(JWT_TOKEN);
        when(jwt.getSubject()).thenReturn(USER_ID.toString());
    }

    @Test
    @DisplayName("Successful user lookup returns PublicUserResponse and forwards Bearer JWT")
    void getUserById_successfulLookup_returnsPublicUserResponse() {
        String json = """
                {
                    "id": "%s",
                    "fullName": "Alice Johnson"
                }
                """.formatted(USER_ID);

        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + JWT_TOKEN))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        PublicUserResponse response = client.getUserById(USER_ID, jwt);

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(USER_ID);
        assertThat(response.fullName()).isEqualTo("Alice Johnson");

        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream 404 throws ResourceNotFoundException")
    void getUserById_downstream404_throwsResourceNotFoundException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("User not found with id: " + USER_ID);

        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream 400 Bad Request throws BadGatewayException")
    void getUserById_downstream400_throwsBadGatewayException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withBadRequest());

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("client error status 400");

        mockServer.verify();
    }

    @Test
    @DisplayName("Downstream 5xx throws ServiceUnavailableException")
    void getUserById_downstream5xx_throwsServiceUnavailableException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("unavailable with status 500");

        mockServer.verify();
    }

    @Test
    @DisplayName("Socket timeout throws ServiceUnavailableException")
    void getUserById_socketTimeout_throwsServiceUnavailableException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure or timeout");

        mockServer.verify();
    }

    @Test
    @DisplayName("Connect exception throws ServiceUnavailableException")
    void getUserById_connectException_throwsServiceUnavailableException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(new ConnectException("Connection refused")));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure or timeout");

        mockServer.verify();
    }

    @Test
    @DisplayName("IO error throws ServiceUnavailableException")
    void getUserById_ioError_throwsServiceUnavailableException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(new IOException("Connection reset by peer")));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure or timeout");

        mockServer.verify();
    }

    @Test
    @DisplayName("Malformed JSON response throws BadGatewayException")
    void getUserById_malformedJson_throwsBadGatewayException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("not valid json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("Invalid or malformed response");

        mockServer.verify();
    }

    @Test
    @DisplayName("Null response body throws BadGatewayException")
    void getUserById_nullBody_throwsBadGatewayException() {
        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("null body");

        mockServer.verify();
    }

    @Test
    @DisplayName("Null ID in response payload throws BadGatewayException")
    void getUserById_nullIdInResponse_throwsBadGatewayException() {
        String json = """
                {
                    "fullName": "Alice Johnson"
                }
                """;

        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("contains null id");

        mockServer.verify();
    }

    @Test
    @DisplayName("Mismatched user ID in response throws BadGatewayException")
    void getUserById_mismatchedUserId_throwsBadGatewayException() {
        UUID wrongId = UUID.randomUUID();
        String json = """
                {
                    "id": "%s",
                    "fullName": "Alice Johnson"
                }
                """.formatted(wrongId);

        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("mismatched user ID");

        mockServer.verify();
    }

    @Test
    @DisplayName("Missing or blank full name in response throws BadGatewayException")
    void getUserById_blankFullName_throwsBadGatewayException() {
        String json = """
                {
                    "id": "%s",
                    "fullName": "   "
                }
                """.formatted(USER_ID);

        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("missing or blank full name");

        mockServer.verify();
    }

    @Test
    @DisplayName("Full name exceeding 100 characters throws BadGatewayException")
    void getUserById_fullNameExceedingLimit_throwsBadGatewayException() {
        String longName = "A".repeat(101);
        String json = """
                {
                    "id": "%s",
                    "fullName": "%s"
                }
                """.formatted(USER_ID, longName);

        mockServer.expect(requestTo(BASE_URL + "/api/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getUserById(USER_ID, jwt))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("exceeds maximum allowed length");

        mockServer.verify();
    }

    @Test
    @DisplayName("Null user ID or null JWT throws InvalidRequestException")
    void getUserById_nullUserIdOrJwt_throwsInvalidRequestException() {
        assertThatThrownBy(() -> client.getUserById(null, jwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("User ID is required");

        assertThatThrownBy(() -> client.getUserById(USER_ID, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Authenticated JWT is required");

        Jwt emptyJwt = mock(Jwt.class);
        when(emptyJwt.getTokenValue()).thenReturn("");
        assertThatThrownBy(() -> client.getUserById(USER_ID, emptyJwt))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Authenticated JWT is required");
    }
}
