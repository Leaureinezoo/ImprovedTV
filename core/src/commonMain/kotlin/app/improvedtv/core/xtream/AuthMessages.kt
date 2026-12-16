package app.improvedtv.core.xtream

/** Message pour un compte refusé ou injoignable (Android et Apple TV). */
fun describeAuth(result: AuthResult): String = when (result) {
    is AuthResult.Success -> ""
    AuthResult.InvalidCredentials -> "Identifiant ou mot de passe refusé."
    is AuthResult.AccountUnavailable -> "Compte indisponible : " + when (result.status) {
        AccountStatus.EXPIRED -> "abonnement expiré."
        AccountStatus.BANNED -> "compte suspendu."
        AccountStatus.DISABLED -> "compte désactivé."
        else -> "statut inconnu."
    }
    is AuthResult.Unreachable -> "Serveur injoignable : ${result.reason}"
    is AuthResult.UnexpectedResponse -> "Réponse inattendue du serveur : ${result.reason}"
}
