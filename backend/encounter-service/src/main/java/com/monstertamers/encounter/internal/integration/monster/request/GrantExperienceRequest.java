package com.monstertamers.encounter.internal.integration.monster.request;

import java.util.List;
import java.util.UUID;

public record GrantExperienceRequest(List<UUID> monsterIds, int baseXp) {
}
