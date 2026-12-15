package app.improvedtv.core.playlist

import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.secret.SecretStore
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamCredentials
import app.improvedtv.core.xtream.XtreamServer

/**
 * Playlists enregistrées : nom, serveur et identifiant en base, mot de passe dans le trousseau du système.
 * Supprimer une playlist efface aussi son secret, son catalogue, son guide TV, ses favoris et ses reprises de lecture.
 */
class PlaylistService(
    private val repo: PlaylistRepository,
    private val secrets: SecretStore,
    private val store: CatalogStore,
    private val userData: UserDataStore,
    private val epgStore: EpgStore,
) {
    /** Si le trousseau refuse le mot de passe, la playlist n'est pas gardée (elle serait inutilisable) et l'erreur est relevée. */
    fun add(name: String, server: XtreamServer, username: String, password: String): Long {
        val id = repo.add(name, server, username)
        try {
            secrets.put(secretKey(id), password)
        } catch (e: Throwable) {
            try {
                repo.delete(id)
            } catch (cleanup: Throwable) {
                e.addSuppressed(cleanup)
            }
            throw e
        }
        return id
    }

    /** Null si la playlist ou son mot de passe n'existe plus (l'utilisateur devra le ressaisir). */
    fun credentials(playlistId: Long): XtreamCredentials? {
        val playlist = repo.all().firstOrNull { it.id == playlistId } ?: return null
        val password = secrets.get(secretKey(playlistId)) ?: return null
        return XtreamCredentials(playlist.server, playlist.username, password)
    }

    fun updatePassword(playlistId: Long, password: String) = secrets.put(secretKey(playlistId), password)

    fun delete(playlistId: Long) {
        store.deletePlaylistData(playlistId)
        epgStore.deletePlaylistData(playlistId)
        userData.deletePlaylistData(playlistId)
        secrets.remove(secretKey(playlistId))
        // Supprimer ne demande pas le code (révision du 15/12) : c'est aussi le recours en cas de code oublié.
        secrets.remove(PlaylistSecrets.pinKey(playlistId))
        secrets.remove(PlaylistSecrets.attemptsKey(playlistId))
        repo.delete(playlistId)
    }

    private fun secretKey(playlistId: Long) = "playlist.$playlistId.password"
}
