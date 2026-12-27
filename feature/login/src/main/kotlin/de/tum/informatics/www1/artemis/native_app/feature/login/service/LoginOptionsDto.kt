package de.tum.informatics.www1.artemis.native_app.feature.login.service

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.Serializable as JavaSerializable

/**
 * Java serializable, so that it can be kept in the saved state of the login.
 */
@Serializable
data class LoginOptionsDto(
    val loginMethod: LoginMethod,
    val idpName: String? = null
) : JavaSerializable

@Serializable
enum class LoginMethod {
    @SerialName("PASSWORD") PASSWORD,
    @SerialName("SAML2") SAML2,
    @SerialName("OIDC") OIDC
}
