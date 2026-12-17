package app.improvedtv.core.xtream

/**
 * Messages d'erreur réseau affichés à l'utilisateur. Les erreurs d'Apple (NSURLErrorDomain) arrivent en anglais, avec
 * l'adresse du serveur : on n'en garde qu'une phrase courte en français (séance Apple TV du 17/12).
 */
object NetworkReasons {
    private val appleCode = Regex("""NSURLErrorDomain Code=(-?\d+)""")

    fun describe(message: String): String {
        val code = appleCode.find(message)?.groupValues?.get(1)?.toIntOrNull() ?: return message
        return when (code) {
            -1022 -> "Connexion non sécurisée (http) refusée par l’appareil."
            -1009, -1020 -> "Pas de connexion Internet."
            -1001 -> "Le serveur du fournisseur ne répond pas (délai dépassé)."
            -1003, -1004, -1005, -1006 -> "Serveur du fournisseur introuvable ou injoignable."
            else -> "Serveur du fournisseur injoignable (erreur réseau $code)."
        }
    }
}
