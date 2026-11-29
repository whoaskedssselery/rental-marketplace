package ru.mirea.rentalmarketplace;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Регистрация и вход со вторым фактором; почтовый сервер заменён заглушкой. */
@SpringBootTest(properties = "app.two-factor.enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TwoFactorTest {
    private static final String EMAIL = "new.renter@example.org";
    private static final String PASSWORD = "Str0ng!Passphrase-42";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void registrationAndLoginRequireCodeFromEmail() throws Exception {
        String registration = challenge(send("/api/auth/register",
                Map.of("email", EMAIL, "displayName", "Новый арендатор", "password", PASSWORD))
                .andExpect(status().isAccepted()));
        String registrationCode = lastCode();

        // До подтверждения войти нельзя.
        send("/api/auth/login", Map.of("email", EMAIL, "password", PASSWORD)).andExpect(status().isUnauthorized());
        send("/api/auth/register/confirm", Map.of("challengeId", registration, "code", wrong(registrationCode)))
                .andExpect(status().isBadRequest());
        send("/api/auth/register/confirm", Map.of("challengeId", registration, "code", registrationCode))
                .andExpect(status().isNoContent());

        String login = challenge(send("/api/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
                .andExpect(status().isAccepted()));
        String loginCode = lastCode();
        send("/api/auth/2fa/verify", Map.of("challengeId", login, "code", loginCode)).andExpect(status().isOk());
        // Код одноразовый.
        send("/api/auth/2fa/verify", Map.of("challengeId", login, "code", loginCode)).andExpect(status().isBadRequest());

        String second = challenge(send("/api/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
                .andExpect(status().isAccepted()));
        String secondCode = lastCode();
        for (int attempt = 0; attempt < 5; attempt++) {
            send("/api/auth/2fa/verify", Map.of("challengeId", second, "code", wrong(secondCode)))
                    .andExpect(status().isBadRequest());
        }
        // После пяти ошибок не принимается даже верный код.
        send("/api/auth/2fa/verify", Map.of("challengeId", second, "code", secondCode))
                .andExpect(status().isBadRequest());
    }

    private ResultActions send(String path, Map<String, String> body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private String challenge(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("challengeId").asText();
    }

    private String lastCode() {
        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, atLeastOnce()).send(message.capture());
        Matcher matcher = Pattern.compile("\\d{6}").matcher(message.getValue().getText());
        assertThat(matcher.find()).isTrue();
        return matcher.group();
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }
}
