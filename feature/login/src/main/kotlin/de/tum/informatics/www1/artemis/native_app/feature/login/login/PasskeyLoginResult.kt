package de.tum.informatics.www1.artemis.native_app.feature.login.login

enum class PasskeyLoginResult {
    LOGGED_IN,

    /**
     * The device offers no passkey for the server, so the user is not logged in.
     */
    NO_PASSKEY,

    /**
     * The user closed the passkey selection, so there is nothing to report.
     */
    CANCELLED,
    FAILED
}
