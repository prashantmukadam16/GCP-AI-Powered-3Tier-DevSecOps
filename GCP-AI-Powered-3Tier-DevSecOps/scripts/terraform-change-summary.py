#!/usr/bin/env python3
"""Allowlist-only Terraform plan summarizer. Never prints values or state attributes."""
import json, sys
from collections import Counter
p = json.load(open(sys.argv[1], encoding='utf-8'))
counts = Counter()
rows = []
for rc in p.get('resource_changes', []):
    change = rc.get('change', {})
    actions = change.get('actions', [])
    action = '+'.join(actions) if actions else 'no-op'
    counts[action] += 1
    rows.append({'address': rc.get('address', '<unknown>'), 'type': rc.get('type', '<unknown>'), 'actions': actions})
print('Terraform plan change summary (addresses/types/actions only; no attribute values):')
for action, count in sorted(counts.items()): print(f'- {action}: {count}')
print('\nResource changes:')
for row in rows: print(f"- {row['actions']} | {row['type']} | {row['address']}")
