"""Lädt offene Daten herunter und bereitet sie für Robby auf.
- Haltestellen: VBB-Fahrplandaten (GTFS), Lizenz CC BY 4.0 (VBB Verkehrsverbund Berlin-Brandenburg GmbH)
- Wörterbuch: WikDict (aus Wiktionary), Lizenz CC BY-SA 3.0
"""
import csv, gzip, io, json, os, re, sqlite3, sys, urllib.request, zipfile

OUT = os.path.join(os.path.dirname(__file__), '..', 'data')
os.makedirs(OUT, exist_ok=True)
UA = {'User-Agent': 'Robby-App-Datenbau (github.com/robertpahl1987-creator/robby)'}

def holen(urls):
    for u in urls:
        try:
            print('lade', u, flush=True)
            with urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=300) as r:
                d = r.read()
                print('  ok', len(d) // 1024, 'KB')
                return d
        except Exception as e:
            print('  fehlgeschlagen:', e)
    return None

def haltestellen():
    z = holen(['https://www.vbb.de/vbbgtfs',
               'https://unternehmen.vbb.de/fileadmin/user_upload/VBB/Dokumente/API-Datensaetze/gtfs-mastscharf/GTFS.zip'])
    if not z: return False
    with zipfile.ZipFile(io.BytesIO(z)) as zf:
        rows = list(csv.DictReader(io.TextIOWrapper(zf.open('stops.txt'), 'utf-8-sig')))
    seen = {}
    for r in rows:
        if r.get('parent_station'): continue
        n = (r.get('stop_name') or '').strip()
        if not n: continue
        try: lat, lon = round(float(r['stop_lat']), 5), round(float(r['stop_lon']), 5)
        except: continue
        seen.setdefault(n, [n, lat, lon])
    liste = sorted(seen.values(), key=lambda x: x[0])
    json.dump({'quelle': 'VBB Verkehrsverbund Berlin-Brandenburg GmbH, CC BY 4.0', 'stand': os.environ.get('STAND', ''), 'h': liste},
              open(os.path.join(OUT, 'haltestellen.json'), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    print('Haltestellen:', len(liste))
    return True

def woerterbuch(paar, datei):
    d = holen([f'https://download.wikdict.com/dictionaries/sqlite/2/{paar}.sqlite3'])
    if not d: return 0
    p = f'/tmp/{paar}.sqlite3'; open(p, 'wb').write(d)
    con = sqlite3.connect(p)
    tabellen = [r[0] for r in con.execute("select name from sqlite_master where type in ('table','view')")]
    print(paar, 'Tabellen:', tabellen)
    eintraege = {}
    if 'simple_translation' in tabellen:
        for wort, trans in con.execute('select written_rep, trans_list from simple_translation'):
            if not wort or not trans: continue
            ts = [t.strip() for t in re.split(r'\s*\|\s*', trans) if t.strip()]
            e = eintraege.setdefault(wort, [])
            for t in ts:
                if t not in e and len(e) < 8: e.append(t)
    zeilen = [f'{w}\t{" | ".join(t)}' for w, t in sorted(eintraege.items(), key=lambda x: x[0].lower()) if '\t' not in w and '\n' not in w]
    with gzip.open(os.path.join(OUT, datei), 'wt', encoding='utf-8', compresslevel=9) as f:
        f.write('\n'.join(zeilen))
    print(paar, 'Einträge:', len(zeilen))
    return len(zeilen)

ok1 = haltestellen()
n1 = woerterbuch('de-en', 'woerterbuch_de_en.tsv.gz')
n2 = woerterbuch('en-de', 'woerterbuch_en_de.tsv.gz')
json.dump({'haltestellen': ok1, 'de_en': n1, 'en_de': n2, 'quelle_woerterbuch': 'WikDict (Wiktionary), CC BY-SA 3.0'},
          open(os.path.join(OUT, 'info.json'), 'w'), ensure_ascii=False)
print('fertig', ok1, n1, n2)
