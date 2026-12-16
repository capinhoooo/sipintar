package com.example.sipintar.data.remote

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy

/** Wire format for the FastAPI backend: snake_case keys, tolerant of fields added later. */
@OptIn(ExperimentalSerializationApi::class)
val SiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    namingStrategy = JsonNamingStrategy.SnakeCase
}
