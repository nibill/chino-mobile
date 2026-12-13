package cloud.nalet.chino.mobile.ui.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What a player tells the account lock of the title it plays: that the
 * title is over here - it played to its end, or went to a TV. Where the
 * server answered again while the player was open, the return to who's
 * watching waits for that title alone ([WhosWatchingOnceTheServerAnswers]),
 * and comes with this.
 */
class TitleOver {
    private val _times = MutableStateFlow(0L)

    /** How often a title was over, since the app started. */
    val times: StateFlow<Long> = _times.asStateFlow()

    /** The title playing played to its end. */
    fun ended() = _times.update { it + 1 }

    /** The title playing goes to a TV. */
    fun castStarted() = _times.update { it + 1 }
}
