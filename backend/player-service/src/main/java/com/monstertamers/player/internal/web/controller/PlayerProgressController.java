package com.monstertamers.player.internal.web.controller;

import com.monstertamers.player.internal.application.PlayerProgressService;
import com.monstertamers.player.internal.web.dto.response.PlayerProgressResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/players/me/progress")
public class PlayerProgressController {

    private final PlayerProgressService playerProgressService;

    @Operation(summary = "Get the authenticated player's overall progress")
    @ApiResponse(responseCode = "200", description = "Progress returned")
    @ApiResponse(responseCode = "401", description = "Authentication is required")
    @ApiResponse(responseCode = "502", description = "Monster or Encounter Service returned no usable data")
    @GetMapping
    public PlayerProgressResponse get(@AuthenticationPrincipal Jwt jwt) {
        UUID accountId = UUID.fromString(jwt.getSubject());
        return playerProgressService.progressFor(accountId);
    }
}
