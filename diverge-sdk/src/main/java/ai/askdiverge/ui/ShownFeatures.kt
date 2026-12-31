package ai.askdiverge.ui

import ai.askdiverge.ChatbotAttachments
import ai.askdiverge.ChatbotFeature
import ai.askdiverge.ChatbotRating

/**
 * What a host that names no features gets: everything, later additions included, but photos, which
 * a host opts in to.
 */
internal val DEFAULT_FEATURES: Set<ChatbotFeature> =
    ChatbotFeature.entries.toSet() - ChatbotFeature.PHOTOS

/**
 * The one set the chat goes by: the host's [features], with [attachments] and [rating] applied on
 * top. Those two came before `features` had a value for what they switch, so
 * [ChatbotAttachments.PHOTO_LIBRARY] adds [ChatbotFeature.PHOTOS] and [ChatbotRating.DISABLED]
 * removes [ChatbotFeature.CONVERSATION_RATING]; their defaults change nothing.
 */
internal fun shownFeatures(
    features: Set<ChatbotFeature>,
    attachments: ChatbotAttachments,
    rating: ChatbotRating
): Set<ChatbotFeature> = buildSet {
    addAll(features)
    if (attachments == ChatbotAttachments.PHOTO_LIBRARY) add(ChatbotFeature.PHOTOS)
    if (rating == ChatbotRating.DISABLED) remove(ChatbotFeature.CONVERSATION_RATING)
}
