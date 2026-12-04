import json, sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
root = json.loads(z.read('assets/pages.json'))
pages = root.get('pages', root) if isinstance(root, dict) else root
ids = []
if isinstance(pages, dict):
    items = [(k, v) for k, v in pages.items()]
else:
    items = [(p.get('id'), p) for p in pages if isinstance(p, dict)]
def size(v):
    return len(json.dumps(v, ensure_ascii=False))
items = [(k, size(v)) for k, v in items if k]
items.sort(key=lambda t: -t[1])
big = [k for k, _ in items[:8]]
rest = [k for k, _ in items[8:]]
step = max(1, len(rest) // 8)
pick = big + rest[::step][:8]
print('\n'.join(pick), file=open(sys.argv[2], 'w'))
print('pages total', len(items), 'picked', len(pick), file=sys.stderr)
