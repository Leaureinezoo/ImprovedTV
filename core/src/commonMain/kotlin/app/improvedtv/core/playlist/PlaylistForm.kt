package app.improvedtv.core.playlist

import app.improvedtv.core.xtream.XtreamAddressParser
import app.improvedtv.core.xtream.XtreamServer

/** Champs du formulaire « Ajouter une playlist » (téléphone, télé, plus tard Apple). */
data class PlaylistFormState(
    val name: String = "",
    val address: String = "",
    val username: String = "",
    val password: String = "",
) {
    override fun toString(): String = "PlaylistFormState(name=$name, address=…, username=…, password=***)"
}

object PlaylistForm {
    /**
     * Saisie ou collage dans le champ adresse. Une adresse de playlist complète (`…/get.php?username=…&password=…`)
     * remplit identifiant et mot de passe, et le champ ne garde que le serveur : le mot de passe n'y reste pas en clair.
     * Le nom, s'il est vide, devient le nom du serveur.
     */
    fun onAddressPasted(state: PlaylistFormState, pasted: String): PlaylistFormState {
        val parsed = XtreamAddressParser.parse(pasted)
        if (parsed == null || (parsed.username == null && parsed.password == null)) return state.copy(address = pasted)
        return state.copy(
            name = state.name.ifBlank { hostOf(parsed.server) },
            address = parsed.server.baseUrl,
            username = parsed.username ?: state.username,
            password = parsed.password ?: state.password,
        )
    }

    /** Ce qui empêche la connexion, champ par champ, ou null si tout est renseigné. L'adresse n'est jamais recopiée. */
    fun problem(state: PlaylistFormState): String? {
        val problems = mutableListOf<String>()
        when {
            state.address.isBlank() -> problems += "Adresse manquante."
            XtreamAddressParser.parse(state.address) == null -> problems += "Adresse illisible."
        }
        if (state.username.isBlank()) problems += "Identifiant manquant."
        if (state.password.isEmpty()) problems += "Mot de passe manquant."
        return problems.joinToString(" ").ifEmpty { null }
    }

    /** Nom enregistré : celui saisi, sinon le nom du serveur (« d.tld »). */
    fun displayName(state: PlaylistFormState, server: XtreamServer): String = state.name.trim().ifBlank { hostOf(server) }

    private fun hostOf(server: XtreamServer) = server.baseUrl.substringAfter("://").substringBefore(':').substringBefore('/')
}
