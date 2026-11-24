package com.project.lovesecret.pairing.dto;

import com.project.lovesecret.common.validation.PairCode;

/** {@code POST /api/pair-requests}: the code as typed, with or without the dash, any case (BR-PC-1). */
public record SendPairRequestRequest(@PairCode String pairCode) {}
