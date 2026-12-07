# Branches and reviews

Treat `main` as a protected branch. Create a branch from the latest `origin/main` for each change and name it `feature/<short-english-description>`, for example `feature/reading-status`. Push the feature branch and open a pull request (PR) against `main`.

Describe the reason for the change, how it was verified, and the results. Before a merge, the pull request carries a review record with every raised item closed and `clean build` passing. Where the author is the only available reviewer, that record stands in for an independent approval; the table below reports what is on record and claims no separate approval.

Use Conventional Commits: `<type>(<scope>): <summary>`. The scope is optional. Write the summary in English and state what changed. Common types are `feat`, `fix`, `test`, `build`, `docs`, and `chore`.

```text
feat(cli): add the list command
test(storage): cover invalid records
```

## Merged pull requests

Recorded from the pull request history (`gh pr list`, `gh pr view`). Review rounds count the recorded review events on a pull request. Each row has exactly one such event: a review with items raised and closed, and no separate approval event on record.

| Branch | PR | Title | Review rounds | Outcome |
| --- | --- | --- | --- | --- |
| `feature/domain-model-persistence` | #1 | feat: add domain model and JSON persistence | 1 (COMMENTED) | merged |
| `feature/cli-commands` | #2 | feat(cli): add command parsing and the first four commands | 1 (COMMENTED) | merged |
| `feature/progress-and-filters` | #3 | feat(cli): add reading progress, tag maintenance and search | 1 (COMMENTED) | merged |
| `feature/stats` | #4 | feat(cli): add whole-list statistics and tag ranking | 1 (COMMENTED) | merged |
| `docs/ai-disclosure` | #6 | docs: state the criteria the project was held to | 1 (COMMENTED) | merged |
