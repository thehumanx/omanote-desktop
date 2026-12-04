package com.iambishistha.omanote.data.db

import androidx.room.TypeConverter
import com.iambishistha.omanote.domain.RecurrenceRule
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** JSON columns for the few non-scalar fields. */
class Converters {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val strings = ListSerializer(String.serializer())

    @TypeConverter fun stringsToJson(v: List<String>?): String? = v?.let { json.encodeToString(strings, it) }

    @TypeConverter fun jsonToStrings(v: String?): List<String>? = v?.let { json.decodeFromString(strings, it) }

    @TypeConverter fun ruleToJson(v: RecurrenceRule?): String? = v?.let { json.encodeToString(RecurrenceRule.serializer(), it) }

    @TypeConverter fun jsonToRule(v: String?): RecurrenceRule? = v?.let { json.decodeFromString(RecurrenceRule.serializer(), it) }
}
