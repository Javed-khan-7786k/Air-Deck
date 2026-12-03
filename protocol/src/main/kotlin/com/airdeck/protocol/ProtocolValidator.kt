package com.airdeck.protocol

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val code: ProtocolErrorCode, val reason: String) : ValidationResult
}

object ProtocolValidator {
    fun validate(envelope: ProtocolEnvelope): ValidationResult {
        if (envelope.protocolVersion != ProtocolConstants.PROTOCOL_VERSION) {
            return ValidationResult.Invalid(
                ProtocolErrorCode.UNSUPPORTED_VERSION,
                "Unsupported protocol version ${envelope.protocolVersion}; expected ${ProtocolConstants.PROTOCOL_VERSION}"
            )
        }
        if (envelope.timestampMs <= 0L) {
            return ValidationResult.Invalid(
                ProtocolErrorCode.INVALID_MESSAGE,
                "timestampMs must be positive"
            )
        }

        return when (val p = envelope.payload) {
            is EventPayload.PairRequest -> {
                if (envelope.eventType != EventType.PAIR_REQUEST) {
                    mismatch(envelope.eventType, "PAIR_REQUEST")
                } else if (p.controllerId.isBlank() || p.controllerName.isBlank()) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_MESSAGE, "controllerId and controllerName required")
                } else if (p.pin.length !in 4..8 || !p.pin.all { it.isDigit() }) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_PIN, "PIN must be 4-8 digits")
                } else {
                    ValidationResult.Valid
                }
            }

            is EventPayload.AuthRequest -> {
                if (envelope.eventType != EventType.AUTH_REQUEST) {
                    mismatch(envelope.eventType, "AUTH_REQUEST")
                } else if (p.controllerId.isBlank() || p.sessionToken.isBlank()) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_TOKEN, "controllerId and sessionToken required")
                } else {
                    ValidationResult.Valid
                }
            }

            is EventPayload.PointerMove -> {
                if (envelope.eventType != EventType.POINTER_MOVE) {
                    mismatch(envelope.eventType, "POINTER_MOVE")
                } else if (!p.dx.isFinite() || !p.dy.isFinite()) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_MESSAGE, "Pointer deltas must be finite")
                } else if (!isOptionalNormalizedValid(p.x) || !isOptionalNormalizedValid(p.y)) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_MESSAGE, "Normalized coordinates must be in [0, 1]")
                } else {
                    ValidationResult.Valid
                }
            }

            is EventPayload.PointerDown -> validateOptionalPoint(envelope.eventType, EventType.POINTER_DOWN, p.x, p.y)
            is EventPayload.PointerUp -> validateOptionalPoint(envelope.eventType, EventType.POINTER_UP, p.x, p.y)
            is EventPayload.LeftClick -> validateOptionalPoint(envelope.eventType, EventType.LEFT_CLICK, p.x, p.y)
            is EventPayload.RightClick -> validateOptionalPoint(envelope.eventType, EventType.RIGHT_CLICK, p.x, p.y)
            is EventPayload.DoubleClick -> validateOptionalPoint(envelope.eventType, EventType.DOUBLE_CLICK, p.x, p.y)
            is EventPayload.LongPress -> validateOptionalPoint(envelope.eventType, EventType.LONG_PRESS, p.x, p.y)

            is EventPayload.Scroll -> {
                if (envelope.eventType != EventType.SCROLL) {
                    mismatch(envelope.eventType, "SCROLL")
                } else if (!p.deltaX.isFinite() || !p.deltaY.isFinite()) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_MESSAGE, "Scroll deltas must be finite")
                } else if (!isOptionalNormalizedValid(p.x) || !isOptionalNormalizedValid(p.y)) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_MESSAGE, "Normalized coordinates must be in [0, 1]")
                } else {
                    ValidationResult.Valid
                }
            }

            is EventPayload.TextInput -> {
                if (envelope.eventType != EventType.TEXT_INPUT) {
                    mismatch(envelope.eventType, "TEXT_INPUT")
                } else if (p.text.isEmpty() || p.text.length > ProtocolConstants.MAX_TEXT_INPUT_LENGTH) {
                    ValidationResult.Invalid(
                        ProtocolErrorCode.INVALID_MESSAGE,
                        "TEXT_INPUT length must be 1..${ProtocolConstants.MAX_TEXT_INPUT_LENGTH}"
                    )
                } else {
                    ValidationResult.Valid
                }
            }

            is EventPayload.KeyDown -> {
                if (envelope.eventType != EventType.KEY_DOWN) mismatch(envelope.eventType, "KEY_DOWN")
                else ValidationResult.Valid
            }

            is EventPayload.KeyUp -> {
                if (envelope.eventType != EventType.KEY_UP) mismatch(envelope.eventType, "KEY_UP")
                else ValidationResult.Valid
            }

            is EventPayload.NavigationAction -> {
                val expected = when (p.action) {
                    NavigationType.BACK -> EventType.BACK
                    NavigationType.HOME -> EventType.HOME
                    NavigationType.RECENT_APPS -> EventType.RECENT_APPS
                }
                if (envelope.eventType != expected) mismatch(envelope.eventType, expected.name)
                else ValidationResult.Valid
            }

            is EventPayload.ScreenMetricsUpdate -> {
                if (p.screenWidthPx <= 0 || p.screenHeightPx <= 0) {
                    ValidationResult.Invalid(ProtocolErrorCode.INVALID_MESSAGE, "Screen dimensions must be positive")
                } else {
                    ValidationResult.Valid
                }
            }

            is EventPayload.AuthChallenge,
            is EventPayload.AuthSuccess,
            is EventPayload.AuthError,
            is EventPayload.HeartbeatPing,
            is EventPayload.HeartbeatPong,
            is EventPayload.CapabilitiesUpdate,
            is EventPayload.ErrorResponse -> ValidationResult.Valid
        }
    }

    private fun validateOptionalPoint(
        actual: EventType,
        expected: EventType,
        x: Float?,
        y: Float?
    ): ValidationResult {
        if (actual != expected) return mismatch(actual, expected.name)
        if (!isOptionalNormalizedValid(x) || !isOptionalNormalizedValid(y)) {
            return ValidationResult.Invalid(
                ProtocolErrorCode.INVALID_MESSAGE,
                "Normalized coordinates must be in [0, 1]"
            )
        }
        return ValidationResult.Valid
    }

    private fun isOptionalNormalizedValid(value: Float?): Boolean =
        value == null || (value.isFinite() && value in 0f..1f)

    private fun mismatch(actual: EventType, expected: String) = ValidationResult.Invalid(
        ProtocolErrorCode.INVALID_MESSAGE,
        "EventType $actual does not match payload $expected"
    )
}

