package com.fuzentrix.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fuzentrix.backend.ai.model.AiChatScope;
import com.fuzentrix.backend.ai.service.CourseChatService;
import com.fuzentrix.backend.dto.response.student.StudentAiChatResponse;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.CustomUserDetailsService;
import com.fuzentrix.backend.security.JwtService;
import com.fuzentrix.backend.service.RedisSessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StudentAiChatController.class)
@Import(StudentAiChatControllerTest.TestSecurityConfig.class)
class StudentAiChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private CourseChatService courseChatService;

    @MockBean
    private JwtService jwtService;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @MockBean
    private RedisSessionService redisSessionService;

    @Test
    void enrolledUserWithCourseAccessCanCallEndpoint() throws Exception {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(courseChatService.chat(eq(courseId), eq(userId), eq(12L), isNull(), eq("Explain arrays")))
                .thenReturn(StudentAiChatResponse.builder()
                        .answer("Arrays store elements contiguously.")
                        .scope(AiChatScope.GENERAL_CS)
                        .provider("openai")
                        .model("gpt-5.4-mini")
                        .usedItemContext(false)
                        .build());

        mockMvc.perform(post("/api/v1/student/courses/{courseId}/ai-chat", courseId)
                        .with(authentication(authenticatedUser(userId, "COURSE_ACCESS")))
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(new RequestBody("Explain arrays", 12L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer").value("Arrays store elements contiguously."))
                .andExpect(jsonPath("$.data.provider").value("openai"))
                .andExpect(jsonPath("$.data.scope").value("GENERAL_CS"));
    }

    @Test
    void unauthenticatedRequestGets401() throws Exception {
        mockMvc.perform(post("/api/v1/student/courses/{courseId}/ai-chat", UUID.randomUUID())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(new RequestBody("Hello", null))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedUserWithoutCourseAccessGets403() throws Exception {
        mockMvc.perform(post("/api/v1/student/courses/{courseId}/ai-chat", UUID.randomUUID())
                        .with(authentication(authenticatedUser(UUID.randomUUID(), "SOME_OTHER_PERMISSION")))
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(new RequestBody("Hello", null))))
                .andExpect(status().isForbidden());
    }

    private UsernamePasswordAuthenticationToken authenticatedUser(UUID userId, String authority) {
        User user = User.builder()
                .id(userId)
                .email("student@example.com")
                .passwordHash("secret")
                .publicUserId("STUD000001")
                .build();
        CustomUserDetails principal = new CustomUserDetails(user);
        return new UsernamePasswordAuthenticationToken(
                principal,
                "n/a",
                List.of(new SimpleGrantedAuthority(authority)));
    }

    private record RequestBody(String message, Long itemId) {
    }

    @TestConfiguration
    @EnableWebSecurity
    @EnableMethodSecurity
    static class TestSecurityConfig {

        @Bean
        SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
            http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                    .exceptionHandling(ex -> ex.authenticationEntryPoint(authenticationEntryPoint()));
            return http.build();
        }

        @Bean
        AuthenticationEntryPoint authenticationEntryPoint() {
            return new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED);
        }
    }
}
