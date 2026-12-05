package com.orthonik.backend.modules.transaction.dto;

import java.time.Instant;
import java.util.List;

public record LimitsResponse(Instant resetsAt, List<LimitResponse> limits) {
}