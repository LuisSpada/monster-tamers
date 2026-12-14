package com.monstertamers.encounter.internal.domain;

import java.util.UUID;

public record LevelUp(UUID monsterId, String name, int fromLevel, int toLevel, int pointsGained) {
}
