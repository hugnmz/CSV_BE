#!/usr/bin/env python3
"""Generate a new local-only secret file; refuse to replace an existing file."""
import base64
import os
from pathlib import Path
import secrets

target = Path(__file__).with_name('lab.env')
template = Path(__file__).with_name('lab.env.example').read_text()
for name in ('CHAT_LAB_DB_PASSWORD', 'CHAT_LAB_MINIO_PASSWORD', 'CHAT_LAB_JWT_SECRET', 'CHAT_TURN_SHARED_SECRET'):
    value = base64.urlsafe_b64encode(secrets.token_bytes(48)).decode()
    template = template.replace(name + '=\n', name + '=' + value + '\n')
descriptor = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(descriptor, 'w') as output:
    output.write(template)
print(f'Created {target}. Fill OAuth settings; secret values were not printed.')
