package com.monstertamers.encounter.internal.domain;

import java.util.UUID;

public record XpAward(UUID monsterId, String name, int xpGained) {
}
