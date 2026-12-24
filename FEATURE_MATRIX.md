# Mera Youtube • TV audit

Baseline: `c72bd63` (tag `checkpoint-mera-youtube-c72bd63`). TV scope; the phone app shares the data layer. Status at inspection, before this upgrade. “Fully working” means verified within the stated scope. See the release report for changes and subsequent tests.

| Feature name | Current implementation status | Official YouTube TV equivalent | Missing functionality | Required changes | API limitations | Testing status |
|---|---|---|---|---|---|---|
| Startup / splash | Partially working | Branded launch | Wrong name, old artwork | Replace TV assets and labels | System splash masks | Cold start passed |
| Local profiles | Partially working | Who’s watching | Guest | Isolate temporary activity | Not Google accounts | Restore inspected |
| Google sign-in, QR, refresh, sign out | Unsupported by available APIs | Switch Google identity | No OAuth client or authorized account service | Register and review separate integration | Device authorization and scopes required | Not available |
| Collapsible rail | Partially working | TV navigation | Topic shortcuts absent | Restore categories and keep library accessible | None | D-pad tested |
| Personalized Home | Fully working | Home feed | Independent local ranking | Retain | No official personal feed | TV and ranking tests |
| Continue watching, new uploads, subscription rows, popular, live, Shorts | Fully working | Home shelves | Availability varies | Retain | Empty shelves omitted | TV tested |
| Refresh / cache / pagination | Fully working | Continuous browsing | No guarantee of new inventory | Retain | Provider throttles | TV and cache tests |
| Keyboard, recent and suggested queries | Partially working | Search | Delete recent, stale responses | History controls, cancel obsolete queries | Suggestions may be empty | Inspected |
| Filtered search | Missing | Search refinements | Date, duration, type, live, Shorts | Filter real results, preserve paging | Some metadata absent | Not yet tested |
| Voice | Partially working | Voice input | Acer engine crash | Retain device guard and phone option | Device speech service | Acer limitation confirmed |
| Native playback | Partially working | Full screen, seek, speed, CC, resume | Configurable defaults and previous | Extend settings and navigation | Streams vary by title | TV playback tested |
| Embedded playback | Partially working | In-app playback | Some actions unavailable | Use only supported iframe controls | No forced quality, HDR or language track selection | TV tested |
| Quality / audio / HDR | Partially working | Format and track settings | Auto cap, audio choice | Expose compatible tracks | Hardware and source dependent | 1080p extractor test |
| Description, chapters, statistics | Partially working | Information panel | Context actions incomplete | Preserve provider metadata | Only supplied values | Source inspected |
| Comments, replies, pinned status | Missing | Read comments | Available in core, no TV panel | Connect TV panel | May be disabled | Phone UI inspected |
| Post / like comments, account likes and subscriptions | Unsupported by available APIs | Account writes | No signed-in write API | Keep feedback local | OAuth / write support required | Not available |
| Long press | Partially working | Options menu | Share and enqueue | Add QR and queue actions | Report in official client | TV menu tested |
| Shorts | Partially working | Vertical swipe feed | Comments, dislike, embedded sizing | Extend existing player | Portrait decoder constraints | Paging tests passed |
| India Explore | Fully working | Explore | Independent popularity results | Retain region and topic filters | Not an official chart | TV pagination tested |
| Subscription feed | Partially working | Subscriptions | Channel filter, order | Filter local uploads | No push notifications or Google sync | RSS implementation inspected |
| Creator pages | Partially working | Channel home and tabs | Badge, popular, latest | Use actual public data | No guaranteed handle or featured item | Inspected |
| You / library | Partially working | Personal library | Continue watching shortcut | Extend shelves | Local profiles only | History verified |
| Playlists | Partially working | Create and manage playlists | Rename, shuffle, reorder, description | Add local editing | No remote privacy writes | Source inspected |
| Queue | Partially working | Play next / queue | No persistent navigation state or editor | Add ordered list and actions | Independent of remote controller queue | Source inspected |
| Playback preferences | Partially working | Defaults | Seek, speed, resume, loop | Profile settings | Capability-dependent | Inspected |
| Appearance | Partially working | Theme, text and navigation | User choices | Add display controls | Physical scaling varies | Acer 720p UI tested |
| Content preferences | Partially working | Country and language | UI translations and restrictions | Retain region and language preferences | No provider restricted-mode guarantee | India tested |
| Privacy and diagnostics | Partially working | History and storage | Pause, independent clear, diagnostics | Add separate controls | Local only | Cache tests passed |
| Phone control and casting | Partially working | Link TV | Code expiry, connection errors | Surface unavailable states | Unofficial pairing subject to service changes | Pairing connection previously observed |
| Updates | Fully working | Update app | Branding | Keep identity and signing | Android confirmation | Signed update tested |
| Error recovery | Partially working | Retry and unavailable states | Stale loading and generic errors | Add timeouts and user messages | Provider may omit cause | Offline cache unit test |
| Performance | Partially working | Smooth scrolling | No benchmarks across devices | Bound background and UI work | No guaranteed frame rate | Acer smoke test only |
