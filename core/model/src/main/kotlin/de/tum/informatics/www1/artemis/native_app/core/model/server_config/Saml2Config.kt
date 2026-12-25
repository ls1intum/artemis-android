package de.tum.informatics.www1.artemis.native_app.core.model.server_config

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

/**
 * From: https://github.com/ls1intum/Artemis/blob/develop/src/main/webapp/app/home/saml2-login/saml2.config.ts
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Saml2Config(
    val identityProviderName: String? = null,
    @JsonNames("button-label")
    val buttonLabel: String? = null,
    val passwordLoginDisabled: Boolean = false,
    val enablePassword: Boolean = false
)