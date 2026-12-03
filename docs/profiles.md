# Bot profiles

Set `DISCORD_BOT_TOKENS` to a JSON object of bot profile names and tokens, for example
`{"default":"BOT_TOKEN_FOR_DEFAULT","moderator":"BOT_TOKEN_FOR_MODERATOR"}`. `DISCORD_BOT_TOKEN`
continues to configure the `default` profile. Values are credentials: keep them out of source control.

REST tools already accept an optional `profile`. Version 1.4.0 also accepts it on Gateway
connect, disconnect, status, events, and raw send; voice join/leave/TTS; and interaction reply.
Omitting it selects `default`. An unknown explicit profile is rejected and reports the configured
names; it never falls back to `default`.

Each selected Gateway profile has a lazily-created, independent connection. Its session, sequence,
resume URL, buffered events, intents, and presence are not shared with any other profile. All
created connections are closed during server shutdown.

Macros already carry a selected profile: `MacroEngine` adds it to endpoint tool steps that do not
provide one. Endpoint steps therefore use the selected profile's REST credential. Macros cannot
invoke the implementation-specific Gateway/voice/interaction tools: their executor intentionally
only resolves registered REST endpoint specifications.
