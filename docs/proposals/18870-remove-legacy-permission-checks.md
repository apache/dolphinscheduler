# Proposal: remove legacy resource permission checks (#18870)

This file is the review proposal only. It is not product documentation and is not published with the website. After the approach is confirmed, the implementation replaces this file. Please do not merge this revision as-is.

## Goal

DSIP-104 (#18718) authorizes project operations through `ProjectAuthorizationService`. `ResourcePermissionCheckService` is still used for global resource management, management-list filtering, project creation, and access-token deletion. Its `permissionKey` argument is unused, and several checks load every resource id only to test membership.

Delete `ResourcePermissionCheckService`, `ResourcePermissionCheckServiceImpl` (including its inner checkers), and `BaseService.canOperatorPermissions()`. Keep the authorization outcomes those checks already produce.

`ProjectAuthorizationService` and the task-level checkers (datasource, resource, sub-workflow) stay. Routes, error codes, and response JSON stay. Read endpoints are not converted to typed VOs (#18871).

## Outcomes to preserve

| Case | Current result | Replacement |
| --- | --- | --- |
| Create, update, delete, and get-by-id for tenant, queue, worker group, environment, alert group, alert plugin instance, and datasource | A non-admin receives `USER_NO_OPERATION_PERM` (`30001`). An administrator succeeds. The passed resource id does not change this, because `permissionCheck` already returns false for a non-admin. | `isAdmin` / `isNotAdmin`. Do not load every id for the check. |
| Paging lists for tenant, queue, datasource, environment, and alert group | A non-admin gets a successful empty page. An administrator sees every row. | Same pages. For tenant and queue, call the existing paging query with no id list. The SQL adds `IN` only when `ids` is non-empty. |
| `GET /projects/analysis/listCommand` and `listErrorCommand` | An administrator sees every project. A general user sees projects where they have `VIEW`. | `projectDao.queryVisibleProjectCodes(userId, isAdmin)`. When `admin` is true the SQL ignores `userId`, matching today's call that passes `0` for an administrator. |
| `POST /projects` | Any existing user passes. `PROJECTS.permissionCheck` already returns true. | Remove that check. A logged-in user can still create a project. |
| `DELETE /access-tokens/{id}` | The leading `ACCESS_TOKEN` check passes for any logged-in user. Deletion then requires the token owner or an administrator. | Remove the leading check. Keep the owner-or-administrator check. |

`QueueServiceImpl.deleteQueueById` calls the old check with `AuthorizationType.TENANT`. A non-admin is already rejected. The replacement is `isNotAdmin`. This does not treat the mismatched type as a separate behavior change.

The session `User` comes from the login interceptor. The old check loads the user row again and rejects a missing row. The replacement uses `userType` on the session user. Normal requests keep the same result.

## Verification after implementation

Unit tests in `dolphinscheduler-api` only. No e2e run and no docs change, because the HTTP contract does not change.

- A general user receives `30001` when creating or deleting a tenant, queue, datasource, or alert group. An administrator succeeds.
- A general user's management list is a successful empty page. An administrator receives the same rows as before.
- A general user can still `POST /projects`.
- A general user can delete their own access token and receives `30001` for another user's token. An administrator can delete any token.
- `listCommand`: an administrator sees commands under all projects; a general user sees only projects where they have `VIEW`.
