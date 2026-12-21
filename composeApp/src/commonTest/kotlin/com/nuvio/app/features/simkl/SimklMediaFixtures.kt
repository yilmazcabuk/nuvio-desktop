package com.nuvio.app.features.simkl

import kotlinx.serialization.json.JsonElement

/** Test fixtures can supply the API's mixed string and numeric IDs. */
internal fun SimklMedia(
    title: String? = null,
    poster: String? = null,
    year: Int? = null,
    runtime: Int? = null,
    ids: Map<String, JsonElement>,
) = SimklMedia(title, poster, year, runtime, ids.toDomainIds())
