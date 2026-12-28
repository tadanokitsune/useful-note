package com.usefulnote.app.model

import java.util.Locale
import java.util.UUID

actual fun platformRandomUuid(): String = UUID.randomUUID().toString()

actual fun platformCurrentTimeMillis(): Long = System.currentTimeMillis()

actual fun platformDefaultLanguageCode(): String = Locale.getDefault().toLanguageTag()
