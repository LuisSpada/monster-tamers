package com.monstertamers.monster.internal.integration.dto;

/** Account-level collection figures used by the Player Service to compose the player's progress. */
public record MonsterSummaryDto(int collectionSize, int teamSize, int pendingPoints) {
}
