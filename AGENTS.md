# Holy Empire RuneLite Plugin - GitHub SSH procedure

For GitHub operations from LCARS-Development, the verified SSH procedure is
persisted at /home/lcarsdev/.local/share/holy-empire/github-ssh.md.
Read that before any git push. This public repository intentionally does not
contain key bytes or private credentials.

The repo's worktrees share a tested core.sshCommand in Git's common config.
Do not override it with generic GIT_SSH_COMMAND. Run Git as lcarsdev and verify
git ls-remote origin HEAD before pushing. Use pinned host keys.

Push only the authorized fix/feature branch. Never merge to main or modify the
RuneLite Plugin Hub manifest without explicit authorization.
Do not install anything on ericDesk.
