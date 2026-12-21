package com.nuvio.app.features.simkl

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class SimklPinResponse(
    override val result: String? = null,
    val message: String? = null,
    @SerialName("device_code") override val deviceCode: String? = null,
    @SerialName("user_code") override val userCode: String? = null,
    @SerialName("verification_uri") override val verificationUri: String? = null,
    @SerialName("verification_url") override val verificationUrl: String? = null,
    @SerialName("expires_in") override val expiresIn: Long? = null,
    override val interval: Int? = null,
    @SerialName("access_token") override val accessToken: String? = null,
) : SimklPinFields
