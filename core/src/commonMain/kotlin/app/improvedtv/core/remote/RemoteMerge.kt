package app.improvedtv.core.remote

/**
 * [merged] : la liste à garder des deux côtés ; [toApplyLocally] : ce que l'appareil doit ajouter, modifier ou
 * supprimer chez lui ; [needsPublish] : l'appareil a des changements que le service n'a pas encore.
 */
data class MergeResult(val merged: List<RemotePlaylist>, val toApplyLocally: List<RemotePlaylist>, val needsPublish: Boolean)

/**
 * Fusion par `uid` (conception du 16/12, § 6.7, révisée) : la plus haute révision gagne ; à égalité, ce qui est déjà
 * publié chez le service gagne. Marques de suppression purgées après 30 jours.
 */
object RemoteMerge {
    const val TOMBSTONE_SECONDS = 30 * 86_400L

    fun merge(local: List<RemotePlaylist>, remote: List<RemotePlaylist>, nowEpochSeconds: Long): MergeResult {
        val localByUid = local.associateBy { it.uid }
        val remoteByUid = remote.associateBy { it.uid }
        val merged = mutableListOf<RemotePlaylist>()
        val toApply = mutableListOf<RemotePlaylist>()
        var needsPublish = false
        for (uid in (localByUid.keys + remoteByUid.keys)) {
            val l = localByUid[uid]
            val r = remoteByUid[uid]
            val winner = when {
                l == null -> r!!.also { if (!it.deleted) toApply += it }
                r == null -> l.also { needsPublish = true }
                l.rev > r.rev -> l.also { needsPublish = true }
                else -> r.also { if (it != l) toApply += it }
            }
            merged += winner
        }
        val kept = merged.filterNot { it.deleted && (it.deletedAt ?: nowEpochSeconds) < nowEpochSeconds - TOMBSTONE_SECONDS }
        return MergeResult(kept, toApply.filter { it in kept || it.deleted }, needsPublish)
    }
}
