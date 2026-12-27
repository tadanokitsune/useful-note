package com.usefulnote.app.model

import java.util.UUID

actual fun platformRandomUuid(): String = UUID.randomUUID().toString()

actual fun platformCurrentTimeMillis(): Long = System.currentTimeMillis()
