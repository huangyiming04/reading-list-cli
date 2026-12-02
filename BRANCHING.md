# Branches and reviews

Treat `main` as a protected branch. Create a branch from the latest `origin/main` for each change and name it `feature/<short-english-description>`, for example `feature/reading-status`. Push the feature branch and open a pull request (PR) against `main`.

Describe the reason for the change, how it was verified, and the results. Merge only after at least one reviewer other than the author approves, review comments are resolved, and `clean build` passes. Keep the review record in the PR.

Use Conventional Commits: `<type>(<scope>): <summary>`. The scope is optional. Write the summary in English and state what changed. Common types are `feat`, `fix`, `test`, `build`, `docs`, and `chore`.

```text
feat(cli): add the list command
test(storage): cover invalid records
```
