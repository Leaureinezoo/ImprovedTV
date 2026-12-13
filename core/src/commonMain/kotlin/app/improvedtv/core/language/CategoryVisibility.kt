package app.improvedtv.core.language

enum class Visibility { SHOWN, HIDDEN, TO_SORT }

object CategoryVisibility {
    /**
     * La décision de l'utilisateur l'emporte ; sinon une langue gardée est montrée, une autre langue cachée,
     * et une catégorie sans langue reconnue va dans « à trier » (ni cachée ni montrée en silence).
     */
    fun resolve(language: String?, keptLanguages: Set<String>, userDecision: Boolean?): Visibility = when {
        userDecision == true -> Visibility.SHOWN
        userDecision == false -> Visibility.HIDDEN
        language == null -> Visibility.TO_SORT
        language in keptLanguages -> Visibility.SHOWN
        else -> Visibility.HIDDEN
    }
}
