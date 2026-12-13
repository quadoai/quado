package com.quadrant.core

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A new random id, the same shape java.util.UUID.randomUUID().toString() gave (lowercase, dashed). */
@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()
