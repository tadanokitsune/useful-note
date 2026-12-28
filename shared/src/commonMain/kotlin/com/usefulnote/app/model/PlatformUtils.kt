package com.usefulnote.app.model

import kotlin.math.PI

expect fun platformRandomUuid(): String

expect fun platformCurrentTimeMillis(): Long

expect fun platformDefaultLanguageCode(): String

internal fun degToRad(deg: Double): Double = deg * (PI / 180.0)

internal fun radToDeg(rad: Double): Double = rad * (180.0 / PI)
