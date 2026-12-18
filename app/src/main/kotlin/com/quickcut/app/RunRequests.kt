package com.quickcut.app

import com.quickcut.domain.repository.InputProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A run asked from the share menu. Kept in memory, so no other app can forge it with an intent. */
@Singleton
class SharedRun @Inject constructor() {
    private var shortcutId: String? = null
    private var text: Pair<String, String>? = null

    fun request(id: String, sharedText: String) {
        shortcutId = id
        text = id to sharedText
    }

    fun takeShortcutId(): String? = shortcutId.also { shortcutId = null }

    fun takeText(id: String): String? = text?.takeIf { it.first == id }?.second?.also { text = null }
}

class Question(val text: String, val answer: CompletableDeferred<String?>)

/** Holds the question a running shortcut is waiting on, for the screen to show. */
@Singleton
class PromptController @Inject constructor() : InputProvider {
    private val _pending = MutableStateFlow<Question?>(null)
    val pending = _pending.asStateFlow()

    override suspend fun ask(question: String): String? {
        val asked = Question(question, CompletableDeferred())
        _pending.value = asked
        return try {
            asked.answer.await()
        } finally {
            _pending.compareAndSet(asked, null)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface PromptModule {
    @Binds fun input(impl: PromptController): InputProvider
}
