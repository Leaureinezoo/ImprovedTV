package app.improvedtv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * viewModelScope tourne sur Dispatchers.Main, absent sur la JVM : on le remplace par Dispatchers.Unconfined, sans horloge
 * de test (chaque runTest garde la sienne). Il n'est jamais retiré : les ViewModels ne sont pas détruits à la fin d'un
 * test, et une lecture en base qui se termine après coup reprendrait sinon sur un Dispatchers.Main absent.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(Dispatchers.Unconfined)
}
