package app.improvedtv.core.language

enum class Visibility { SHOWN, HIDDEN }

/** AUTO : décidé par les langues (et le réglage « sans langue ») ; MANUAL : choix de l'utilisateur. */
enum class VisibilitySource { AUTO, MANUAL }

object CategoryVisibility {
    /**
     * Révision du 15/12 : le choix manuel l'emporte ; sinon une langue sélectionnée est montrée, une autre cachée ;
     * une catégorie sans langue suit le réglage « Catégories sans langue » ([noLanguageShown], cachées par défaut).
     */
    fun resolve(language: String?, keptLanguages: Set<String>, noLanguageShown: Boolean, userDecision: Boolean?): Visibility = when {
        userDecision == true -> Visibility.SHOWN
        userDecision == false -> Visibility.HIDDEN
        language == null -> if (noLanguageShown) Visibility.SHOWN else Visibility.HIDDEN
        language in keptLanguages -> Visibility.SHOWN
        else -> Visibility.HIDDEN
    }

    fun source(userDecision: Boolean?): VisibilitySource = if (userDecision == null) VisibilitySource.AUTO else VisibilitySource.MANUAL
}
