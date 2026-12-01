package com.expensetracker.splittingservice.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.expensetracker.splittingservice.config.DateTimeConfig;
import com.expensetracker.splittingservice.config.SecurityConfig;
import com.expensetracker.splittingservice.dto.AddMemberRequest;
import com.expensetracker.splittingservice.dto.CreateGroupRequest;
import com.expensetracker.splittingservice.dto.CreateSharedExpenseRequest;
import com.expensetracker.splittingservice.dto.ExpenseSplitResponse;
import com.expensetracker.splittingservice.dto.GroupBalancesResponse;
import com.expensetracker.splittingservice.dto.GroupDetailsResponse;
import com.expensetracker.splittingservice.dto.GroupMemberResponse;
import com.expensetracker.splittingservice.dto.GroupResponse;
import com.expensetracker.splittingservice.dto.MemberBalanceResponse;
import com.expensetracker.splittingservice.dto.SettlementResponse;
import com.expensetracker.splittingservice.dto.SharedExpenseResponse;
import com.expensetracker.splittingservice.exception.BadGatewayException;
import com.expensetracker.splittingservice.exception.DuplicateResourceException;
import com.expensetracker.splittingservice.exception.ForbiddenException;
import com.expensetracker.splittingservice.exception.GlobalExceptionHandler;
import com.expensetracker.splittingservice.exception.ResourceNotFoundException;
import com.expensetracker.splittingservice.exception.ServiceUnavailableException;
import com.expensetracker.splittingservice.security.JwtConfig;
import com.expensetracker.splittingservice.security.RestAccessDeniedHandler;
import com.expensetracker.splittingservice.security.RestAuthenticationEntryPoint;
import com.expensetracker.splittingservice.security.TestJwtHelper;
import com.expensetracker.splittingservice.service.GroupService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = GroupController.class)
@Import({
        SecurityConfig.class,
        JwtConfig.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        DateTimeConfig.class
})
@TestPropertySource(properties = {
        "jwt.secret=" + TestJwtHelper.TEST_SECRET,
        "jwt.issuer=" + TestJwtHelper.TEST_ISSUER,
        "jwt.audience=" + TestJwtHelper.TEST_AUDIENCE
})
class GroupControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GroupService groupService;

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID GROUP_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID TARGET_USER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Test
    @DisplayName("POST /api/groups with valid body and JWT returns 201 Created")
    void createGroup_validRequest_returns201() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        LocalDateTime now = LocalDateTime.now();

        GroupMemberResponse member = new GroupMemberResponse(USER_ID, "Alice", now);
        GroupDetailsResponse response = new GroupDetailsResponse(GROUP_ID, "Flatmates", USER_ID, now, List.of(member));
        when(groupService.createGroup(any(CreateGroupRequest.class), any(Jwt.class))).thenReturn(response);

        String json = """
                {
                    "name": "Flatmates"
                }
                """;

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(GROUP_ID.toString()))
                .andExpect(jsonPath("$.name").value("Flatmates"))
                .andExpect(jsonPath("$.createdBy").value(USER_ID.toString()))
                .andExpect(jsonPath("$.members[0].userId").value(USER_ID.toString()));
    }

    @Test
    @DisplayName("GET /api/groups with valid JWT returns 200 OK and group list")
    void getUserGroups_authenticatedUser_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        LocalDateTime now = LocalDateTime.now();

        GroupResponse g1 = new GroupResponse(GROUP_ID, "Flatmates", USER_ID, now);
        when(groupService.getUserGroups(any(Jwt.class))).thenReturn(List.of(g1));

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(GROUP_ID.toString()))
                .andExpect(jsonPath("$[0].name").value("Flatmates"));
    }

    @Test
    @DisplayName("GET /api/groups/{id} returns 200 OK and details for group member")
    void getGroupDetails_authorizedMember_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        LocalDateTime now = LocalDateTime.now();

        GroupMemberResponse member = new GroupMemberResponse(USER_ID, "Alice", now);
        GroupDetailsResponse response = new GroupDetailsResponse(GROUP_ID, "Flatmates", USER_ID, now, List.of(member));
        when(groupService.getGroupDetails(eq(GROUP_ID), any(Jwt.class))).thenReturn(response);

        mockMvc.perform(get("/api/groups/" + GROUP_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GROUP_ID.toString()))
                .andExpect(jsonPath("$.members[0].fullName").value("Alice"));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/members returns 201 Created when member added")
    void addMember_validRequest_returns201() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        LocalDateTime now = LocalDateTime.now();

        GroupMemberResponse m1 = new GroupMemberResponse(USER_ID, "Alice", now);
        GroupMemberResponse m2 = new GroupMemberResponse(TARGET_USER_ID, "Bob", now.plusMinutes(5));
        GroupDetailsResponse response = new GroupDetailsResponse(GROUP_ID, "Flatmates", USER_ID, now, List.of(m1, m2));

        when(groupService.addMember(eq(GROUP_ID), any(AddMemberRequest.class), any(Jwt.class))).thenReturn(response);

        String json = """
                {
                    "userId": "%s"
                }
                """.formatted(TARGET_USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[1].userId").value(TARGET_USER_ID.toString()));
    }

    @Test
    @DisplayName("POST /api/groups with blank name returns 400 Bad Request")
    void createGroup_blankName_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        String json = """
                {
                    "name": "   "
                }
                """;

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/members with null userId returns 400 Bad Request")
    void addMember_nullUserId_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        String json = "{}";

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("Requests without token return 401 Unauthorized")
    void request_missingToken_returns401() throws Exception {
        mockMvc.perform(get("/api/groups"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("Requests with expired token return 401 Unauthorized")
    void request_expiredToken_returns401() throws Exception {
        String expiredToken = TestJwtHelper.generateExpiredToken(USER_ID);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("Requests with untrusted issuer return 401 Unauthorized")
    void request_invalidIssuer_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithInvalidIssuer(USER_ID);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Requests with wrong audience return 401 Unauthorized")
    void request_invalidAudience_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithInvalidAudience(USER_ID);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Requests with non-UUID subject return 401 Unauthorized")
    void request_invalidSubject_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithInvalidSubject("not-a-uuid");

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Requests without expiration claim return 401 Unauthorized")
    void request_missingExpiration_returns401() throws Exception {
        String token = TestJwtHelper.generateTokenWithoutExpiration(USER_ID);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/groups/{id} when caller is not a member returns 403 Forbidden")
    void getGroupDetails_callerNotMember_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupDetails(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ForbiddenException("Access denied: caller is not a member of this group"));

        mockMvc.perform(get("/api/groups/" + GROUP_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Access denied: caller is not a member of this group"));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/members when caller is not creator returns 403 Forbidden")
    void addMember_callerNotCreator_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.addMember(eq(GROUP_ID), any(AddMemberRequest.class), any(Jwt.class)))
                .thenThrow(new ForbiddenException("Only the group creator can add members"));

        String json = """
                {
                    "userId": "%s"
                }
                """.formatted(TARGET_USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GET /api/groups/{id} for nonexistent group returns 404 Not Found")
    void getGroupDetails_nonexistentGroup_returns404() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupDetails(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ResourceNotFoundException("Group not found with id: " + GROUP_ID));

        mockMvc.perform(get("/api/groups/" + GROUP_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/members for duplicate member returns 409 Conflict")
    void addMember_duplicateMember_returns409() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.addMember(eq(GROUP_ID), any(AddMemberRequest.class), any(Jwt.class)))
                .thenThrow(new DuplicateResourceException("User is already a member of this group"));

        String json = """
                {
                    "userId": "%s"
                }
                """.formatted(TARGET_USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("User is already a member of this group"));
    }

    @Test
    @DisplayName("Downstream User Service malformed response returns 502 Bad Gateway")
    void createGroup_downstreamMalformed_returns502() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.createGroup(any(CreateGroupRequest.class), any(Jwt.class)))
                .thenThrow(new BadGatewayException("Downstream User Service returned malformed response"));

        String json = """
                {
                    "name": "Flatmates"
                }
                """;

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    @DisplayName("Downstream User Service unavailable returns 503 Service Unavailable")
    void createGroup_downstreamUnavailable_returns503() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.createGroup(any(CreateGroupRequest.class), any(Jwt.class)))
                .thenThrow(new ServiceUnavailableException("Downstream User Service unavailable"));

        String json = """
                {
                    "name": "Flatmates"
                }
                """;

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    @DisplayName("Spoofed identity header does not override validated JWT identity")
    void spoofedIdentityHeader_doesNotOverrideJwtIdentity() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID spoofedId = UUID.fromString("99999999-9999-9999-9999-999999999999");

        when(groupService.getUserGroups(any(Jwt.class))).thenReturn(List.of());

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-User-Id", spoofedId.toString()))
                .andExpect(status().isOk());

        ArgumentCaptor<Jwt> jwtCaptor = ArgumentCaptor.forClass(Jwt.class);
        verify(groupService).getUserGroups(jwtCaptor.capture());
        assertThat(jwtCaptor.getValue().getSubject()).isEqualTo(USER_ID.toString());
    }

    @Test
    @DisplayName("POST /api/groups/{id}/expenses with valid payload returns 201 Created")
    void createSharedExpense_validRequest_returns201() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID expenseId = UUID.randomUUID();

        ExpenseSplitResponse s1 = new ExpenseSplitResponse(UUID.randomUUID(), USER_ID, new BigDecimal("50.00"));
        ExpenseSplitResponse s2 = new ExpenseSplitResponse(UUID.randomUUID(), TARGET_USER_ID, new BigDecimal("50.00"));
        SharedExpenseResponse response = new SharedExpenseResponse(
                expenseId, GROUP_ID, USER_ID, "Dinner", new BigDecimal("100.00"), "EQUAL",
                LocalDate.of(2026, 11, 28), LocalDateTime.now(), List.of(s1, s2)
        );

        when(groupService.createSharedExpense(eq(GROUP_ID), any(CreateSharedExpenseRequest.class), any(Jwt.class)))
                .thenReturn(response);

        String json = """
                {
                    "title": "Dinner",
                    "totalAmount": 100.00,
                    "paidBy": "%s",
                    "participantIds": ["%s", "%s"],
                    "expenseDate": "2026-11-28"
                }
                """.formatted(USER_ID, USER_ID, TARGET_USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(expenseId.toString()))
                .andExpect(jsonPath("$.title").value("Dinner"))
                .andExpect(jsonPath("$.totalAmount").value(100.00))
                .andExpect(jsonPath("$.splits.length()").value(2));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/expenses with blank title returns 400 Bad Request")
    void createSharedExpense_blankTitle_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        String json = """
                {
                    "title": "   ",
                    "totalAmount": 100.00,
                    "participantIds": ["%s"],
                    "expenseDate": "2026-11-28"
                }
                """.formatted(USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/expenses with negative amount returns 400 Bad Request")
    void createSharedExpense_negativeAmount_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        String json = """
                {
                    "title": "Dinner",
                    "totalAmount": -50.00,
                    "participantIds": ["%s"],
                    "expenseDate": "2026-11-28"
                }
                """.formatted(USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/expenses with empty participants returns 400 Bad Request")
    void createSharedExpense_emptyParticipants_returns400() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        String json = """
                {
                    "title": "Dinner",
                    "totalAmount": 100.00,
                    "participantIds": [],
                    "expenseDate": "2026-11-28"
                }
                """;

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/expenses when caller not member returns 403 Forbidden")
    void createSharedExpense_callerNotMember_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.createSharedExpense(eq(GROUP_ID), any(CreateSharedExpenseRequest.class), any(Jwt.class)))
                .thenThrow(new ForbiddenException("Access denied: caller is not a member of this group"));

        String json = """
                {
                    "title": "Dinner",
                    "totalAmount": 100.00,
                    "participantIds": ["%s"],
                    "expenseDate": "2026-11-28"
                }
                """.formatted(USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("POST /api/groups/{id}/expenses for nonexistent group returns 404 Not Found")
    void createSharedExpense_nonexistentGroup_returns404() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.createSharedExpense(eq(GROUP_ID), any(CreateSharedExpenseRequest.class), any(Jwt.class)))
                .thenThrow(new ResourceNotFoundException("Group not found with id: " + GROUP_ID));

        String json = """
                {
                    "title": "Dinner",
                    "totalAmount": 100.00,
                    "participantIds": ["%s"],
                    "expenseDate": "2026-11-28"
                }
                """.formatted(USER_ID);

        mockMvc.perform(post("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/expenses returns 200 OK and list of shared expenses")
    void getGroupExpenses_authorizedMember_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID expenseId = UUID.randomUUID();

        ExpenseSplitResponse s1 = new ExpenseSplitResponse(UUID.randomUUID(), USER_ID, new BigDecimal("50.00"));
        SharedExpenseResponse response = new SharedExpenseResponse(
                expenseId, GROUP_ID, USER_ID, "Groceries", new BigDecimal("50.00"), "EQUAL",
                LocalDate.of(2026, 11, 28), LocalDateTime.now(), List.of(s1)
        );

        when(groupService.getGroupExpenses(eq(GROUP_ID), any(Jwt.class)))
                .thenReturn(List.of(response));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(expenseId.toString()))
                .andExpect(jsonPath("$[0].title").value("Groceries"))
                .andExpect(jsonPath("$[0].totalAmount").value(50.00));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/expenses when caller not member returns 403 Forbidden")
    void getGroupExpenses_callerNotMember_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupExpenses(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ForbiddenException("Access denied: caller is not a member of this group"));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/expenses for nonexistent group returns 404 Not Found")
    void getGroupExpenses_nonexistentGroup_returns404() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupExpenses(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ResourceNotFoundException("Group not found with id: " + GROUP_ID));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/expenses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/balances with valid auth returns 200 OK")
    void getGroupBalances_validRequest_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        MemberBalanceResponse b1 = new MemberBalanceResponse(USER_ID, "Alice", new BigDecimal("100.00"), new BigDecimal("50.00"), new BigDecimal("50.00"));
        MemberBalanceResponse b2 = new MemberBalanceResponse(TARGET_USER_ID, "Bob", new BigDecimal("0.00"), new BigDecimal("50.00"), new BigDecimal("-50.00"));
        SettlementResponse s1 = new SettlementResponse(TARGET_USER_ID, "Bob", USER_ID, "Alice", new BigDecimal("50.00"));

        GroupBalancesResponse response = new GroupBalancesResponse(
                GROUP_ID,
                new BigDecimal("100.00"),
                List.of(b1, b2),
                List.of(s1)
        );

        when(groupService.getGroupBalances(eq(GROUP_ID), any(Jwt.class))).thenReturn(response);

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/balances")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(GROUP_ID.toString()))
                .andExpect(jsonPath("$.totalExpenses").value(100.00))
                .andExpect(jsonPath("$.balances").isArray())
                .andExpect(jsonPath("$.balances.length()").value(2))
                .andExpect(jsonPath("$.balances[0].netBalance").value(50.00))
                .andExpect(jsonPath("$.settlements").isArray())
                .andExpect(jsonPath("$.settlements.length()").value(1))
                .andExpect(jsonPath("$.settlements[0].amount").value(50.00));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/balances without auth returns 401 Unauthorized")
    void getGroupBalances_withoutAuth_returns401() throws Exception {
        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/balances"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/groups/{id}/balances when caller not member returns 403 Forbidden")
    void getGroupBalances_callerNotMember_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupBalances(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ForbiddenException("Access denied: caller is not a member of this group"));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/balances")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/balances for nonexistent group returns 404 Not Found")
    void getGroupBalances_nonexistentGroup_returns404() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupBalances(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ResourceNotFoundException("Group not found with id: " + GROUP_ID));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/balances")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/balances when downstream User Service fails returns 503")
    void getGroupBalances_downstreamUnavailable_returns503() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupBalances(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ServiceUnavailableException("Downstream User Service unavailable"));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/balances")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/settlements with valid auth returns 200 OK")
    void getGroupSettlements_validRequest_returns200() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        SettlementResponse s1 = new SettlementResponse(TARGET_USER_ID, "Bob", USER_ID, "Alice", new BigDecimal("50.00"));
        when(groupService.getGroupSettlements(eq(GROUP_ID), any(Jwt.class))).thenReturn(List.of(s1));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/settlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fromUserId").value(TARGET_USER_ID.toString()))
                .andExpect(jsonPath("$[0].toUserId").value(USER_ID.toString()))
                .andExpect(jsonPath("$[0].amount").value(50.00));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/settlements without auth returns 401 Unauthorized")
    void getGroupSettlements_withoutAuth_returns401() throws Exception {
        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/settlements"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/groups/{id}/settlements when caller not member returns 403 Forbidden")
    void getGroupSettlements_callerNotMember_returns403() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupSettlements(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ForbiddenException("Access denied: caller is not a member of this group"));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/settlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/settlements for nonexistent group returns 404 Not Found")
    void getGroupSettlements_nonexistentGroup_returns404() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);

        when(groupService.getGroupSettlements(eq(GROUP_ID), any(Jwt.class)))
                .thenThrow(new ResourceNotFoundException("Group not found with id: " + GROUP_ID));

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/settlements")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /api/groups/{id}/balances ignores spoofed identity headers")
    void getGroupBalances_spoofedIdentityHeader_doesNotOverrideJwtIdentity() throws Exception {
        String token = TestJwtHelper.generateValidToken(USER_ID);
        UUID spoofedId = UUID.fromString("99999999-9999-9999-9999-999999999999");

        GroupBalancesResponse response = new GroupBalancesResponse(GROUP_ID, BigDecimal.ZERO, List.of(), List.of());
        when(groupService.getGroupBalances(eq(GROUP_ID), any(Jwt.class))).thenReturn(response);

        mockMvc.perform(get("/api/groups/" + GROUP_ID + "/balances")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-User-Id", spoofedId.toString()))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<Jwt> captor = org.mockito.ArgumentCaptor.forClass(Jwt.class);
        verify(groupService).getGroupBalances(eq(GROUP_ID), captor.capture());
        assertThat(captor.getValue().getSubject()).isEqualTo(USER_ID.toString());
    }
}
