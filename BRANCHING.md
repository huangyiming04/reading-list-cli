# Branching model

The initial build was committed to local `main` before the remote was connected. The branch and review process begins with the first feature after that initial push.

Protect `main` against direct pushes. Start each feature from the latest `origin/main` and name the branch `feature/<short-description>`, for example `feature/reading-status`.

Open a pull request against `main`. Explain the change and include the verification commands and results. Before merging, obtain approval from at least one reviewer other than the author, resolve review comments, and verify that `clean build` passes.

Use Conventional Commits: `<type>(<scope>): <summary>`. The scope is optional. Write the summary in English. Examples:

```text
feat(cli): add the list command
test(storage): cover invalid records
```
