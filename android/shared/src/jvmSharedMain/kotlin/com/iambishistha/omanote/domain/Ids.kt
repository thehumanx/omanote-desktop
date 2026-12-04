package com.iambishistha.omanote.domain

import java.util.UUID

/** packages/shared/src/id.ts */
fun randomId(): String = UUID.randomUUID().toString()
