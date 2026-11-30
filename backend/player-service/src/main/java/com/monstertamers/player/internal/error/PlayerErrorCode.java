package com.monstertamers.player.internal.error;

import com.monstertamers.web.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum PlayerErrorCode implements ErrorCode {

    PROGRESS_UNAVAILABLE(
            "player.progress_unavailable",
            HttpStatus.BAD_GATEWAY,
            "Player progress could not be loaded from the Monster or Encounter Service"
    );

    private final String code;
    private final HttpStatus status;
    private final String messageTemplate;
}
