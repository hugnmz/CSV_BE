#!/usr/bin/env python3
"""Save a tunnel token locally without echoing it or replacing an existing file."""
from getpass import getpass
import os
from pathlib import Path

target = Path(__file__).with_name('tunnel-token.secret')
if target.exists():
    raise SystemExit('Token file already exists; no changes made.')
token = getpass('Cloudflare tunnel token (hidden): ').strip()
if not token or any(c.isspace() for c in token):
    raise SystemExit('Paste only the token, not the Docker install command.')
fd = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(fd, 'w') as output:
    output.write(token + '\n')
print('Saved local token. Its value was not printed.')
