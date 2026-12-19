package app.cosmoscope.link

import app.cosmoscope.errors.Friendly
import app.cosmoscope.errors.FriendlyError

/**
 * A failed answer from MuCephei, in plain words. The code, message and detail MuCephei sent stay available as technical
 * details. Different answers stay different: "needs_user" and "denied" are permission problems, "unavailable" is a reach problem.
 */
internal fun linkProblem(r: MuCepheiClient.Reply.Fail): FriendlyError {
    val technical = listOfNotNull(
        "code: ${r.code}",
        r.message.takeIf { it.isNotBlank() }?.let { "message: $it" },
        r.detail?.takeIf { it.isNotBlank() }?.let { "detail: $it" },
    ).joinToString("\n")
    return when (r.code) {
        "needs_user" -> FriendlyError("Link MuCephei first (open the \u25BE menu, then Link an app).")
        "unavailable" -> FriendlyError("MuCephei couldn't be reached. Check that it is installed, and open it once if it was just updated.", technical)
        "denied" -> FriendlyError(r.message.ifBlank { "MuCephei doesn't allow that. Check what the link permits." }, technical)
        else -> Friendly.explain(r.message.ifBlank { null }, "MuCephei couldn't do that.").copy(details = technical)
    }
}
