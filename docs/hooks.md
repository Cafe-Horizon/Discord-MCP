# Gateway HTTP hooks

Gateway hooks are an implementation-specific Discord-MCP extension, not an MCP feature. They run
independently of MCP tool calls: when this server buffers a Discord Gateway dispatch event, it can
asynchronously send a compact HTTP notification.

## Configuration

Set `DISCORD_HOOK_SUBSCRIPTIONS` to a JSON array. Every entry has a profile, URL, and exact Discord
Gateway event names. `mentionOnly` and `includeContent` default to `false`; `headers` is optional.

```json
[
  {
    "profile": "moderator",
    "url": "https://hooks.example.invalid/discord-events",
    "events": ["MESSAGE_CREATE", "INTERACTION_CREATE"],
    "mentionOnly": true,
    "includeContent": false,
    "headers": {"Authorization": "Bearer EXAMPLE_VALUE"}
  }
]
```

The profile must match the profile used to connect the Gateway. Event names are exact and
case-sensitive. With `mentionOnly`, a notification is sent only when the event's `mentions` list
contains that profile bot's user ID, learned from its `READY` event. Before `READY`, these
subscriptions do not notify.

## Payload and failures

The JSON payload contains `type`, `profile`, `receivedAt` (epoch milliseconds), and `ids`. `ids`
contains available `guildId`, `channelId`, `messageId`, and `authorId` values only. `content` is
included only if the subscription enabled `includeContent` and the event has message content. Raw
Gateway event data is never sent.

Delivery is asynchronous and cannot block or fail Gateway event buffering. Failures are logged
without payload contents and there is no retry queue in this version. Consumers can recover missed
events through `discord_gateway_events` for the same profile.
