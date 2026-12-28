# Readable Chat Format

The UTF-8 ZIP has one JSON object per conversation under `chats/`, optionally inside its folder. A companion text entry shares the same base name when both formats are selected. Titles are sanitized and collisions get numbered in chat list order. Generated pictures are in `chats/images/`. Filenames are presentation only.

## Version 1

Detect `format` equal to `phosphor-readable-chat` and integer `format_version` equal to 1. The app label is `Phosphor Shines`. Earlier unversioned objects have no reliable source identity. Keep their existing `name`, optional `folder_name`, `messages` and message properties readable. Refuse unknown versions before modifying the viewer database.

| Field | Meaning |
| --- | --- |
| `chat_id` | Stored chat identity, including the existing legacy name fallback. Distinct IDs may have identical content. |
| `exported_at` | Archive capture time in Unix milliseconds. Never substitute it for a missing message time. |
| `messages` | Array in storage order. Preserve positions of historical null slots but skip them for display. An empty array is a readable empty history. |
| `index`, `message_id` | Zero based position and stored message ID. For pre-ID messages the fallback is a name UUID over UTF-8 chat ID, decimal index, lowercase bot flag and literal message body separated by NUL. It survives repeated exports and migration. Editing or shifting an unidentified row can change its fallback. |
| `role`, `name`, `text` | User or assistant (`user`, `assistant`), rendered speaker and literal body. Keep original `message`, `isBot` and additional stored metadata. |
| `timestamp`, `date`, `time` | Stored message time in Unix milliseconds when available and its localized display. |
| `variants`, `responseGroup`, `includes` | Stored JSON strings for alternate replies, grouped replies and attachments. Preserve version links, references and unknown fields. A reference need not have a bundled binary. |

Token accounting is excluded. Thinking is optional, including in nested reply metadata. The memory export has a separate schema with raw `app_chats`, memory relationships and `export_meta`. An unavailable history has no messages array and marks the export incomplete.

## Viewer Import Contract

The separate Claude History Viewer importer is future work. Stream entries and messages. Use provider `speakgpt`, key conversations by (chat_id, provider) and messages within them by message_id. Preserve annotations transactionally. Do not merge same-title chats or repeated text. An incremental ZIP includes whole changed conversations and independently changed files. Absence carries no deletion instruction. Import never modifies phone data.
