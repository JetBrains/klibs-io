# Project likes

A visitor sees the total with the project data. Their own like updates the button and total immediately;
the mutation response supplies the saved state. Reloading requests current totals again. There is no polling.

## Storage

- `project.likes_count`: nonnegative `BIGINT`, initially zero. Project insertion explicitly lists its
  metadata columns so this counter receives its database default.
- `project_like`: generated `BIGINT` ID, project ID, local user UUID, unique project/user pair.
- A transaction locks the project row, changes the user's like if needed, and changes the total.
  Repeating a like or unlike leaves the result unchanged.
- Deleting a project cascades to its likes. Hard-deleting a user with likes is restricted: an eventual
  account-deletion flow must remove their likes and update totals in the same transaction.

## API

| Method | Path | Body | Response |
| --- | --- | --- | --- |
| PUT | `/user/project-likes` | `{ "projectId": 42 }` | `{ "projectId": 42, "likesCount": 25, "likedByMe": true }` |
| DELETE | `/user/project-likes` | `{ "projectId": 42 }` | `{ "projectId": 42, "likesCount": 24, "likedByMe": false }` |
| POST | `/user/project-likes/status` | `{ "projectIds": [42, 43] }` | `{ "projects": [{ "projectId": 42, "likesCount": 25, "likedByMe": true }, ...] }` |

Project IDs must be positive; a status request accepts 1–100 distinct IDs. Missing or hidden projects return
404 on mutation. All endpoints use the existing `/user/**` session and Origin protection. The local user
UUID comes from the authenticated principal. Responses are private and are not cached.

Project details, search, categories and comparison return the public `likesCount` field. Search and
categories read totals for their result IDs in a batch from PostgreSQL, independently of index refreshes.
Frontend requests for project details, categories and comparison bypass the shared Next.js data cache.

## Frontend

`AuthenticationProvider` owns the shared account state. `runAuthenticatedAction` waits for the account
check and displays a sign-in-required notification for guests or an expired session (401).
It does not navigate away or repeat a mutation. Sign-in remains available from the account icon.

Each project view passes its current project list through `useProjectLikesPage`. `ProjectLikesProvider`
batches the status requests, deduplicates project IDs, and shares results between duplicate cards.
Guests do not request personal states. Transient status failures retry on network restoration or returning to the tab.
The status response reads counts and personal flags together in one database query. The frontend keeps
the current page's loaded states containing counts and personal flags, updated by mutation responses
and subsequent status responses. Leaving the view clears its loaded states; buttons do not register themselves. Returning
to the tab also refreshes this state so changes in another tab can be observed.

Reads overlapping a mutation are discarded. When a page load or refresh overlaps a write, the frontend
waits for pending writes to finish and then reads status again. A new page snapshot alone is not evidence
that its totals are newer than a mutation response. An ordinary successful mutation needs no extra read.

Likes appear at the bottom of vertical and horizontal project cards, and at the right of the project
description next to the edit link. They do not appear in the sidebar or comparison table. The unselected
icon is an outline; the selected icon is filled black. Hover adds a light gray rounded background.
All like buttons display the exact count without abbreviation.

A failed mutation restores the previous button and count without an error notification or tooltip. Repeated clicks while
the project mutation is pending are disabled. The backend remains the authority for authentication and totals.
