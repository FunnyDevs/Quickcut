package com.quickcut.data

import android.content.Context
import com.quickcut.domain.model.Message
import com.quickcut.domain.model.MessageException

/** The text of a domain [Message] in the user's language. */
fun Message.text(context: Context): String {
    val id = when (key) {
        Message.Key.TOO_MANY_STEPS -> R.string.msg_too_many_steps
        Message.Key.BAD_REPEAT_COUNT -> R.string.msg_bad_repeat_count
        Message.Key.CANCELLED -> R.string.msg_cancelled
        Message.Key.BAD_TIME_RANGE -> R.string.msg_bad_time_range
        Message.Key.NOT_A_NUMBER -> R.string.msg_not_a_number
        Message.Key.UNKNOWN_ERROR -> R.string.msg_unknown_error
        Message.Key.NEED_ADDRESS -> R.string.msg_need_address
        Message.Key.BAD_HEADER -> R.string.msg_bad_header
        Message.Key.BAD_LINE -> R.string.msg_bad_line
        Message.Key.MISSING_EXTRA_NAME -> R.string.msg_missing_extra_name
        Message.Key.UNKNOWN_FIELD -> R.string.msg_unknown_field
        Message.Key.NEED_ACTION_OR_CLASS -> R.string.msg_need_action_or_class
        Message.Key.CLASS_NEEDS_PACKAGE -> R.string.msg_class_needs_package
        Message.Key.BAD_EXTRA_VALUE -> R.string.msg_bad_extra_value
        Message.Key.NOT_FOUND_TITLE -> R.string.msg_not_found_title
        Message.Key.NOT_FOUND_TEXT -> R.string.msg_not_found_text
        Message.Key.AMBIGUOUS_TITLE -> R.string.msg_ambiguous_title
        Message.Key.AMBIGUOUS_TEXT -> R.string.msg_ambiguous_text
    }
    return context.getString(id, *args.toTypedArray())
}

/** Why something failed, as text for the user: a domain message is translated, anything else already carries its text. */
fun Throwable.userText(context: Context): String =
    (this as? MessageException)?.msg?.text(context) ?: message ?: Message(Message.Key.UNKNOWN_ERROR).text(context)
