package de.tum.informatics.www1.artemis.native_app.core.test

import org.junit.rules.ExternalResource
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.Security
import java.security.cert.Certificate
import java.util.Collections
import java.util.Date
import java.util.Enumeration

/**
 * Registers an in-memory "AndroidKeyStore" for the duration of a test. Robolectric has no Android keystore, but the
 * push cleanup of the session gate deletes its key from it whenever a session begins or ends.
 *
 * Only keys are supported, certificates are not. Every test starts with an empty keystore.
 */
class FakeAndroidKeyStoreRule : ExternalResource() {

    private var installed = false

    override fun before() {
        if (Security.getProvider(PROVIDER_NAME) == null) {
            Security.addProvider(FakeAndroidKeyStoreProvider())
            installed = true
        }
    }

    override fun after() {
        if (installed) {
            Security.removeProvider(PROVIDER_NAME)
            installed = false
        }
    }

    private companion object {
        const val PROVIDER_NAME = "AndroidKeyStore"
    }

    private class FakeAndroidKeyStoreProvider : Provider(PROVIDER_NAME, 1.0, "In-memory AndroidKeyStore for tests") {

        private val storedKeys: MutableMap<String, Key> = Collections.synchronizedMap(mutableMapOf())

        init {
            putService(
                object : Service(this, "KeyStore", PROVIDER_NAME, FakeAndroidKeyStoreSpi::class.java.name, null, null) {
                    override fun newInstance(constructorParameter: Any?): Any = FakeAndroidKeyStoreSpi(storedKeys)
                }
            )
        }
    }

    private class FakeAndroidKeyStoreSpi(private val entries: MutableMap<String, Key>) : KeyStoreSpi() {

        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit

        override fun engineStore(stream: OutputStream?, password: CharArray?) =
            throw UnsupportedOperationException("The AndroidKeyStore cannot be stored")

        override fun engineGetKey(alias: String, password: CharArray?): Key? = entries[alias]

        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) {
            entries[alias] = key
        }

        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) =
            throw UnsupportedOperationException("Encoded keys are not supported")

        override fun engineSetCertificateEntry(alias: String, cert: Certificate) =
            throw UnsupportedOperationException("Certificates are not supported")

        override fun engineDeleteEntry(alias: String) {
            entries.remove(alias)
        }

        override fun engineAliases(): Enumeration<String> = Collections.enumeration(entries.keys.toList())

        override fun engineContainsAlias(alias: String): Boolean = entries.containsKey(alias)

        override fun engineSize(): Int = entries.size

        override fun engineIsKeyEntry(alias: String): Boolean = entries.containsKey(alias)

        override fun engineIsCertificateEntry(alias: String): Boolean = false

        override fun engineGetCertificate(alias: String): Certificate? = null

        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null

        override fun engineGetCertificateAlias(cert: Certificate): String? = null

        override fun engineGetCreationDate(alias: String): Date? = null
    }
}
