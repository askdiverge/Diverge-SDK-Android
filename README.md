# Diverge SDK for Android

Open-source ecommerce SDK for **Android**.

> iOS SDK: [Diverge-SDK-iOS](https://github.com/askdiverge/Diverge-SDK-iOS)

## Requirements

| | |
|--|--|
| minSdk | **24** |
| compileSdk | 37 |
| Kotlin | 2.2+ |
| JDK | 17 |

## Installation

```kotlin
dependencies {
    implementation("ai.askdiverge:diverge-sdk:1.1.1")
}
```

Coordinates: group `ai.askdiverge`, artifact `diverge-sdk`, from [Maven Central](https://central.sonatype.com/).

For local development of this repository only:

```kotlin
implementation(project(":diverge-sdk"))
```

Prefer version pins / GitHub Releases — do not track `main`. Releases follow SemVer: `1.x.y` keeps the
public API and wire contract stable; patch versions fix, minor versions add, a major version is the only
place a breaking change may land.

## Usage

The SDK renders the conversation and nothing else — the host supplies the session token and data
lifecycle, and owns how the chat is presented and dismissed.

```kotlin
// Your backend calls, each returning a Result.
class HostChatbotCallbacks(private val session: VisitorSession) : ChatbotCallbacks {
    override suspend fun fetchToken(): Result<String> = session.currentToken()
    override suspend fun createNewToken(): Result<String> = session.renewToken()
    override suspend fun deleteChatData(): Result<Unit> = session.deleteData()
}

if (isChatOpen) {
    ChatbotBottomSheet(
        chatbotCallbacks = remember { HostChatbotCallbacks(session) },
        onDismiss = { isChatOpen = false }
    )
}
```

To show the chat full screen or as a navigation destination instead, use `ChatbotScreen`. It takes
the same parameters and adds a back control; `onDismiss` runs when the visitor goes back, after any
rating prompt.

```kotlin
composable("chat") {
    ChatbotScreen(
        chatbotCallbacks = remember { HostChatbotCallbacks(session) },
        onDismiss = { navController.popBackStack() }
    )
}
```

The screen keeps its content clear of the system bars, the display cutout and the keyboard, so draw
it edge to edge. It draws in your activity's window, so set `android:windowSoftInputMode="adjustResize"`
on that activity in your manifest, or the keyboard can cover the composer. Inside a `Scaffold`, consume the padding you apply around it
(`Modifier.padding(padding).consumeWindowInsets(padding)`), so the same inset is not added twice.

Every parameter is documented in the KDoc shipped with the artifact.

**Session tokens** — your backend mints visitor tokens with your Diverge API key; the SDK asks
for them through `fetchToken()` and `createNewToken()`. A token lasts 7 days from when it was
issued, and its `exp` claim says when it expires.

- `fetchToken()` runs when the chat has no token: when it starts (the chat outlives one opening of
  the sheet), after the API rejects its token (at once for the chat's configuration, otherwise on
  Retry or the next open), after `sessionInvalidations()` emits and after a successful Delete my
  data. Until the token expires, return it, so the chat continues the visitor's conversation. Once
  it has expired, exchange it with [`POST /api/v1/chat/auth/reset`][auth-reset], which keeps the
  visitor and starts a new conversation; when there is none, or `/auth/reset` answers 401 (more
  than 30 days past expiry, or after the visitor's data was deleted), issue a new visitor with
  [`POST /api/v1/chat/auth`][auth]. Store the new token as the visitor's current one before
  returning it.
- `createNewToken()` runs when the visitor starts a new conversation. Exchange the current token
  with `/auth/reset`, which keeps the visitor and starts an empty conversation, or issue a new
  visitor with `/auth` when there is none or the exchange answers 401; store the new token as the
  visitor's current one and return it.
- `deleteChatData()` runs when the visitor deletes their data. Delete it with
  [`DELETE /api/v1/chat`][delete] and the visitor's token as the bearer; if that answers 401,
  exchange the token with `/auth/reset` and try once more with the new one. Once the deletion
  succeeds, forget the stored token before returning: the API no longer accepts it, and the chat
  calls `fetchToken()` as soon as this returns. If there is no stored token because this callback
  or a `visitor.data.deleted` event already removed it, the data is deleted: return success.
  Return failure in every other case, so the visitor is not told their data was deleted when your
  backend cannot confirm it.
- `sessionInvalidations()` emits when the visitor logs in or out. A `createNewToken()` or
  `deleteChatData()` under way still runs to its end, and the chat ignores its result: leave the
  token you have since stored for the next visitor in place, and set no session metadata for the
  earlier one. What those two callbacks store or forget themselves needs no emission.

A token the API refuses keeps the chat on its error screen until `fetchToken()` returns one the API
accepts. When the visitor's data is deleted elsewhere, the API sends a signed `visitor.data.deleted`
webhook if webhook delivery is configured for the chatbot in that environment: once its signature
checks out, forget the stored token whose `sub` claim is the event's `visitor.id`. Without webhook
delivery, a refused token stays until it expires. `DELETE /api/v1/chat` deletes only the visitor
whose token it is given. A visitor you replaced with a new one because `/auth/reset` refused its
token (more than 30 days past expiry) keeps its conversations, which no API call can delete
afterwards. Every `/auth/reset` starts a new conversation: called on every `fetchToken()` call, it
starts one each time the chat starts, and the visitor never sees their earlier messages.

[auth]: https://docs.askdiverge.ai/api#chatbot-api/tag/visitor-auth/POST/api/v1/chat/auth
[auth-reset]: https://docs.askdiverge.ai/api#chatbot-api/tag/visitor-auth/POST/api/v1/chat/auth/reset
[delete]: https://docs.askdiverge.ai/api#chatbot-api/tag/visitor-privacy/DELETE/api/v1/chat

**`environment`** — which Diverge backend the SDK talks to. Defaults to `DivergeEnvironment.PRODUCTION`;
a host that says nothing keeps talking to the live API. Use `DivergeEnvironment.DEVELOPMENT` to integrate
against backend changes before they are released. The SDK owns the URLs for both.

```kotlin
environment = DivergeEnvironment.DEVELOPMENT
```

**`attachments`** — whether the visitor may pick photos: in the composer, to send to the assistant
or a live agent, on the card shown when the assistant asks for a photo, and in in-chat forms.
`ChatbotAttachments.PHOTO_LIBRARY` offers them through the Android Photo Picker (no storage
permission), and so does `ChatbotFeature.PHOTOS` in `features`, next to the chat's other switches.
Defaults to `ChatbotAttachments.DISABLED`, which leaves the choice to `features`. Read once, when
the chat's ViewModel is created, so changing it while the sheet's ViewModel is alive has no effect.

```kotlin
attachments = ChatbotAttachments.PHOTO_LIBRARY
```

**`rating`** — whether dismissing the sheet may offer a conversation rating (`POST /chat/rate`)
after the visitor has sent at least one message. `ChatbotRating.DISABLED` closes immediately without
that prompt, and so does leaving `ChatbotFeature.CONVERSATION_RATING` out of `features`. Defaults to
`ChatbotRating.ENABLED`, which leaves the choice to `features`. Livechat CSAT still owns the close
when that feedback prompt applies. Read once, when the chat's ViewModel is created, so changing it
while the sheet's ViewModel is alive has no effect.

```kotlin
rating = ChatbotRating.DISABLED
```

**`features`** — the parts of the chat your app shows, and the one place to switch each on or off.
Defaults to every `ChatbotFeature` the SDK supports except `PHOTOS`, including those a later version
adds. Pass another set to keep a feature out of your app while the same chatbot offers it elsewhere,
such as on your website; the chat leaves out what belongs to a feature outside the set. The first
three below are also requested from the chat API with every call, and reach the visitor when they
are switched on for the chatbot in the Diverge dashboard too. The others are switched in your app.
`attachments = ChatbotAttachments.PHOTO_LIBRARY` keeps photos on even without `PHOTOS` in the set.
Read once, when the chat's ViewModel is created, so changing it while the sheet's ViewModel is alive
has no effect.

| | |
|--|--|
| `PRODUCT_RECOMMENDATIONS` | Product cards in the assistant's replies. |
| `CONTACT_FORMS` | The assistant's contact, support-ticket and custom forms, and its photo requests, which also need `PHOTOS`. |
| `LIVECHAT` | The handover card, the livechat control and the waiting-room form shown while the visitor queues. Messages from an earlier livechat session stay in the conversation's history. |
| `PHOTOS` | The composer's attach control, the card shown when the assistant asks for a photo, and photo fields in forms and support tickets. Off by default. |
| `CONVERSATION_RATING` | The question for a rating when the visitor closes the chat. The rating of a livechat session belongs to `LIVECHAT`. |
| `BANNERS` | The banners set in the Diverge dashboard for the page the chat is opened from. Without it they are not fetched. |
| `DATA_DOWNLOAD` | "Download my data" on the Privacy & Data sheet. The privacy policy and "Delete my data" stay without it. |

```kotlin
// Every feature, photos included
features = ChatbotFeature.entries.toSet()

// The default without livechat
features = ChatbotFeature.entries.toSet() - setOf(ChatbotFeature.PHOTOS, ChatbotFeature.LIVECHAT)
```

Without `LIVECHAT` the chat does not look for an open livechat session, and
`onLivechatSessionChange` reports `INACTIVE`. While the visitor is with an agent elsewhere, such as on
your website, a message sent here is refused and offered for retry until that session closes.

**`onLivechatSessionChange`** — optional. Once the visitor's livechat session has been read, the
SDK calls this with it (`LivechatSessionInfo`: inactive / waiting / active, with the agent's name /
closed) on each presentation of the sheet, then on every change while the sheet is on screen. Use
it for host badges or to offer reopening a chat closed mid-session. Nothing is delivered while the
sheet is hidden, where the poller stays parked. Treat the value as the current state, not an event:
it can be delivered again unchanged (for example after a configuration change), and rapid
intermediate changes may be skipped. Pass it by name, as below, not as a trailing lambda.

```kotlin
onLivechatSessionChange = { info ->
    // e.g. badge the launcher with info.status / info.agentDisplayName
}
```

**`font`** — which font the chat draws in when you pass no `fontFamily`. Defaults to
`ChatbotFont.HOST`, your Material 3 theme's font. Pass `ChatbotFont.DASHBOARD` to use the Android font
set for the chatbot in the Diverge dashboard. The SDK downloads it once and keeps one font under your
app's cache directory; the chat opens in your theme's font, switches when the dashboard's is ready,
and stays in yours when it cannot be loaded (on Android 7, that includes a `.ttc` collection). Read
once, when the chat's ViewModel is created.

```kotlin
font = ChatbotFont.DASHBOARD
```

**`currentPage`** and **`currentPageProvider`** — optional. `currentPage` is the page the chat was
opened from; it picks the in-chat banners and is sent with each message, form submission and livechat
handover. When the page changes while the chat is open, pass `currentPageProvider` as well: a
`suspend` hook the SDK calls on the main thread as each of those is sent. When it returns null or a
failure, throws or takes longer than 2 seconds, `currentPage` is sent instead, so it never holds back
a send. A hook that blocks the main thread instead of suspending still blocks the chat. Both are forwarded as they are and must describe the screen, never the person. Pass
`currentPageProvider` by name, not as a trailing lambda.

```kotlin
currentPage = "/products/sneakers",
currentPageProvider = { Result.success(navigator.currentRoute) }
```

### Session metadata

**`sessionMetadata`** — optional. Attach what your CS systems need to identify the visitor, the
same way the web widget's `setMetadata` and `setSignedMetadata` do. Create one
`ChatbotSessionMetadata` when the app starts, keep it next to your `ChatbotCallbacks`, and pass it to
every sheet. Call it from any thread at any time, before the chat is shown too; calls are sent in
order while a chat is on screen with a session, and wait in memory for the next chat shown
otherwise. Read once, when the chat's ViewModel is created.

```kotlin
val sessionMetadata = ChatbotSessionMetadata()

sessionMetadata.setMetadata(
    mapOf(
        "storeSlug" to "boozt-se",
        "languageCode" to "sv",
        "platformName" to "android",
        "screen" to currentScreen.id
    )
)

ChatbotBottomSheet(
    chatbotCallbacks = callbacks,
    onDismiss = { isChatOpen = false },
    sessionMetadata = sessionMetadata
)
```

Values are `String`, `Boolean`, `Int`, `Long`, `Float`, `Double`, `null`, and `List` or
`Map<String, *>` of those, nested at most 20 levels deep. A call the backend would refuse whole is
dropped on its own and logged through `ChatbotLogger` without its values: one with any other
value, a NaN or infinite number, deeper nesting, a top-level key `verified_metadata` or
`signed_metadata`, or the key `__proto__`, `prototype` or `constructor` at any depth. Repeated
calls deep-merge into the session's metadata. It comes from the device, so treat it as untrusted.
The backend reads numbers as doubles, so send an id above 2^53 as a `String`, not a `Long`.
For trusted values, have your backend sign an RS256 JWT (`iat` and `exp` at most 15 minutes apart)
with the key you registered for the chatbot, and pass it on:

```kotlin
sessionMetadata.setSignedMetadata(myAuth.signedChatMetadata())
```

Its claims are verified and stored as verified metadata, and actions use them only while the newest
token is unexpired. A token has to be unexpired when it reaches the backend, and it is sent only
while a chat is on screen, so sign one on login, again as you present the chat, and on a timer
shorter than its lifetime while the chat is open. Of the tokens set while no chat is shown, the
newest one is sent. A token the backend refuses is dropped.

When the visitor signs out, call `sessionMetadata.clear()` before your `sessionInvalidations()`
emits, so nothing set for that visitor reaches the next one's session. After the visitor deletes
their data, anything not yet sent is dropped too. A conversation reset starts a new session without
the metadata the old one got, so call `setMetadata` and `setSignedMetadata` again from your
`createNewToken()` or later: calls made during a reset wait and go to the new session.

## Versioning

Root [`VERSION`](VERSION). After changing it:

```bash
./scripts/sync-version.sh
./scripts/check-version.sh
```

Push a SemVer tag (`v1.0.0`) for a GitHub Release / Maven Central version. Patch for fixes (`1.0.1`),
minor for additive features (`1.1.0`), major for a breaking public-API or wire-contract change (`2.0.0`).
The SDK sends its version to the backend on every call, so the tag and `VERSION` must agree.

## License

[Apache-2.0](LICENSE.md) — Copyright © 2026 Diverge
