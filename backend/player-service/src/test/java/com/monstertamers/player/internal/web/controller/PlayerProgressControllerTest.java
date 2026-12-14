package com.monstertamers.player.internal.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monstertamers.player.internal.application.PlayerProgressService;
import com.monstertamers.player.internal.web.dto.response.PlayerProgressResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class PlayerProgressControllerTest {

    @Mock
    private PlayerProgressService playerProgressService;

    @Mock
    private Jwt jwt;

    @InjectMocks
    private PlayerProgressController controller;

    @Test
    void get_usesJwtSubjectAndReturnsProgress() {
        UUID accountId = UUID.randomUUID();
        PlayerProgressResponse progress =
                new PlayerProgressResponse("Tamer-1234", 8, 3, 3, 5, 2, false, 7, 2);
        when(jwt.getSubject()).thenReturn(accountId.toString());
        when(playerProgressService.progressFor(accountId)).thenReturn(progress);

        assertThat(controller.get(jwt)).isEqualTo(progress);
        verify(playerProgressService).progressFor(accountId);
    }

    @Test
    void get_rejectsInvalidJwtSubject() {
        when(jwt.getSubject()).thenReturn("not-a-uuid");

        assertThatThrownBy(() -> controller.get(jwt)).isInstanceOf(IllegalArgumentException.class);
    }
}
