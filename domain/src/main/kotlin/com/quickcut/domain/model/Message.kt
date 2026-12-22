package com.quickcut.domain.model

/**
 * Something to tell the user that the domain cannot write itself: it has no strings, so it names the message
 * and the screens turn it into text in the user's language.
 */
data class Message(val key: Key, val args: List<String> = emptyList()) {
    enum class Key {
        TOO_MANY_STEPS, BAD_REPEAT_COUNT, CANCELLED, BAD_TIME_RANGE, NOT_A_NUMBER, UNKNOWN_ERROR,
        NEED_ADDRESS, BAD_HEADER, BAD_LINE, MISSING_EXTRA_NAME, UNKNOWN_FIELD, NEED_ACTION_OR_CLASS,
        CLASS_NEEDS_PACKAGE, BAD_EXTRA_VALUE,
        NOT_FOUND_TITLE, NOT_FOUND_TEXT, AMBIGUOUS_TITLE, AMBIGUOUS_TEXT,
    }
}

/** An error whose text is a [Message]: shown in the user's language by whoever catches it. */
class MessageException(val msg: Message) : Exception(msg.key.name)

fun fail(key: Message.Key, vararg args: String): Nothing = throw MessageException(Message(key, args.toList()))
