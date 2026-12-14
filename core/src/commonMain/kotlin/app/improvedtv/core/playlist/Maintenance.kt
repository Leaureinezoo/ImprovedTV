package app.improvedtv.core.playlist

import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.db.ImprovedTVDatabase
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.userdata.UserDataStore
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Ménage au lancement de l'app, sur un fil d'arrière-plan. */
object Maintenance {
    private val GUIDE_FILE = Regex("""xmltv-\d+\.xml""")

    /**
     * Supprime catalogue, guide, favoris, reprises et décisions des playlists qui n'existent plus (suppression
     * interrompue par un arrêt de l'app), puis les fichiers de guide temporaires `xmltv-*.xml` restés dans [cacheDir].
     * À appeler avant tout rechargement : un guide en cours de téléchargement serait supprimé.
     * Renvoie le nombre de playlists disparues nettoyées.
     */
    fun cleanOrphans(db: ImprovedTVDatabase, cacheDir: Path, fileSystem: FileSystem = SystemFileSystem): Int {
        val orphans = (
            db.catalogQueries.orphanPlaylistIds().executeAsList() +
                db.epgQueries.orphanPlaylistIds().executeAsList() +
                db.userDataQueries.orphanPlaylistIds().executeAsList()
            ).toSet()
        val catalog = CatalogStore(db)
        val epg = EpgStore(db)
        val userData = UserDataStore(db) { 0L }
        for (playlistId in orphans) {
            catalog.deletePlaylistData(playlistId)
            epg.deletePlaylistData(playlistId)
            userData.deletePlaylistData(playlistId)
        }
        if (fileSystem.exists(cacheDir)) {
            fileSystem.list(cacheDir).filter { GUIDE_FILE.matches(it.name) }.forEach { fileSystem.delete(it, mustExist = false) }
        }
        return orphans.size
    }
}
