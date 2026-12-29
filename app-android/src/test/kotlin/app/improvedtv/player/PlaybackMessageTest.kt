package app.improvedtv.player

import kotlin.test.Test
import kotlin.test.assertEquals

/** Messages de lecture lisibles (retour de l'émulateur Google TV du 19/12 : « ERROR_CODE_DECODING_FAILED »). */
class PlaybackMessageTest {
    @Test
    fun videoTheDeviceCannotDecode() {
        val expected = "Cet appareil ne sait pas décoder cette vidéo (format trop lourd, par exemple 4K HEVC 10 bits)."
        assertEquals(expected, playbackMessage("ERROR_CODE_DECODING_FAILED"))
        assertEquals(expected, playbackMessage("ERROR_CODE_DECODER_INIT_FAILED"))
        assertEquals(expected, playbackMessage("ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES"))
        assertEquals(expected, playbackMessage("ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"))
    }

    @Test
    fun networkAndServerProblems() {
        assertEquals("Le serveur ne répond pas. Réessaie dans un instant.", playbackMessage("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"))
        assertEquals("Le serveur ne répond pas. Réessaie dans un instant.", playbackMessage("ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT"))
        assertEquals("Ce contenu n'est pas disponible chez le fournisseur.", playbackMessage("ERROR_CODE_IO_BAD_HTTP_STATUS"))
    }

    @Test
    fun subscriptionUsedOnAnotherDevice() = assertEquals(
        "Le direct a été coupé plusieurs fois de suite. Ton abonnement est sans doute utilisé sur un autre appareil. " +
            "Arrête-le, puis choisis à nouveau la chaîne.",
        playbackMessage(PlayerController.USED_ELSEWHERE),
    )

    @Test
    fun unknownCodesStayVisibleForDiagnosis() = assertEquals("Lecture impossible (ERROR_CODE_UNSPECIFIED)", playbackMessage("ERROR_CODE_UNSPECIFIED"))
}
