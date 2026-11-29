package com.monstertamers.monster.internal.web.dto.request;

import com.monstertamers.monster.internal.domain.Stat;
import jakarta.validation.constraints.NotNull;

public record SpendStatPointRequest(@NotNull Stat stat) {
}
