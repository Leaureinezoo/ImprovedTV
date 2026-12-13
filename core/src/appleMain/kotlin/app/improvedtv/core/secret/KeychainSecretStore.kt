package app.improvedtv.core.secret

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlock
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/** Échec d'une opération Keychain ; [status] est l'OSStatus renvoyé (jamais la valeur du secret). */
class KeychainException(val status: Int, message: String) : IllegalStateException("$message (statut $status)")

/**
 * Secrets dans le Keychain d'Apple (mot de passe générique, service « app.improvedtv »).
 * Écriture par mise à jour puis ajout (jamais « effacer puis ajouter » : un échec ne doit pas perdre l'ancien
 * mot de passe) ; tout échec lève une exception, sans jamais inclure la valeur dans le message.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class KeychainSecretStore(private val service: String = "app.improvedtv") : SecretStore {

    override fun put(key: String, value: String) {
        val data = NSString.create(string = value).dataUsingEncoding(NSUTF8StringEncoding)
            ?: throw KeychainException(0, "Keychain : valeur non encodable")
        val dataRef = CFBridgingRetain(data)
        try {
            val updated = withQuery(key) { query ->
                val attributes = CFDictionaryCreateMutable(null, 1.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
                CFDictionaryAddValue(attributes, kSecValueData, dataRef)
                try {
                    SecItemUpdate(query, attributes)
                } finally {
                    CFRelease(attributes)
                }
            }
            if (updated == errSecSuccess) return
            if (updated != errSecItemNotFound) throw KeychainException(updated, "Keychain : mise à jour refusée")
            val added = withQuery(key, extra = listOf(kSecValueData to dataRef, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlock)) {
                SecItemAdd(it, null)
            }
            if (added != errSecSuccess) throw KeychainException(added, "Keychain : écriture refusée")
        } finally {
            CFRelease(dataRef)
        }
    }

    override fun get(key: String): String? = memScoped {
        val result = alloc<CFTypeRefVar>()
        val status = withQuery(key, extra = listOf(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)) {
            SecItemCopyMatching(it, result.ptr)
        }
        if (status != errSecSuccess) return@memScoped null
        val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
    }

    override fun remove(key: String) {
        val status = withQuery(key) { SecItemDelete(it) }
        if (status != errSecSuccess && status != errSecItemNotFound) throw KeychainException(status, "Keychain : suppression refusée")
    }

    /**
     * Construit la requête Keychain (classe, service, compte + extra), l'exécute puis libère ce qu'elle a retenu.
     * Les valeurs de [extra] appartiennent à l'appelant (le dictionnaire les retient lui-même le temps de la requête).
     */
    private fun <R> withQuery(key: String, extra: List<Pair<CFTypeRef?, CFTypeRef?>> = emptyList(), block: (CFDictionaryRef?) -> R): R {
        val serviceRef = CFBridgingRetain(NSString.create(string = service))
        val accountRef = CFBridgingRetain(NSString.create(string = key))
        val pairs = listOf<Pair<CFTypeRef?, CFTypeRef?>>(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to serviceRef,
            kSecAttrAccount to accountRef,
        ) + extra
        val query = CFDictionaryCreateMutable(null, pairs.size.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        for ((k, v) in pairs) CFDictionaryAddValue(query, k, v)
        try {
            return block(query)
        } finally {
            CFRelease(query)
            CFRelease(serviceRef)
            CFRelease(accountRef)
        }
    }
}
