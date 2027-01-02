"""Build SMIX charts from public metadata. No audio or Instagram requests."""
import datetime as dt
import email.utils
import json
from pathlib import Path
import urllib.request

FEED = 'https://rss.marketingtools.apple.com/api/v2/in/music/most-played/100/songs.json'
DATA = Path(__file__).resolve().parents[1] / 'data'
OUTPUT = DATA / 'trending.json'


def build(feed, reels, previous, now):
    observed = email.utils.parsedate_to_datetime(feed['updated'])
    if not dt.timedelta(minutes=-10) <= now - observed <= dt.timedelta(hours=24):
        raise ValueError('India feed timestamp outside the freshness window')
    def song(row):
        result = dict(id=str(row['id']), title=row['name'].strip(), artist=row['artistName'].strip(),
                      releaseDate=row['releaseDate'])
        if not all(result.values()):
            raise ValueError('Incomplete metadata')
        return result
    top = [song(x) for x in feed['results'][:100]]
    if not top or len(top) != len(set(x['id'] for x in top)):
        raise ValueError('Empty or duplicate chart')
    new = sorted((x for x in top if 0 <= (now.date() - dt.date.fromisoformat(x['releaseDate'])).days < 30),
                 key=lambda x: x['releaseDate'], reverse=True)
    manual = []
    for x in reels:
        title, artist = x['title'].strip(), x['artist'].strip()
        date = dt.date.fromisoformat(x['dateAdded'])
        if not title or not artist or date > now.date():
            raise ValueError('Check reels.json title, artist and dateAdded')
        manual.append(dict(id='reel:'+title.casefold()+'|'+artist.casefold(), title=title, artist=artist,
                           dateAdded=date.isoformat()))
    manual.sort(key=lambda x: x['dateAdded'], reverse=True)
    if len(set(x['id'] for x in manual)) != len(manual) or len(manual)>100:
        raise ValueError('Reels must have up to 100 unique entries')
    result = dict(schema=1, updatedAt=observed.isoformat(), generatedAt=now.isoformat())
    for key, rows in [('top',top),('new',new),('reels',manual)]:
        old = {x['id']:x['rank'] for x in previous.get(key,{}).get('songs',[])}
        ranked = [dict(x, rank=i, movement=old[x['id']]-i if x['id'] in old else None)
                  for i,x in enumerate(rows,1)]
        result[key] = dict(source='SMIX editorial' if key=='reels' else 'Apple Music · India', songs=ranked)
    return result


if __name__ == '__main__':
    previous = json.loads(OUTPUT.read_text()) if OUTPUT.exists() else {}
    with urllib.request.urlopen(FEED, timeout=35) as response:
        feed = json.load(response)['feed']
    now = dt.datetime.now(dt.timezone.utc)
    result = build(feed,json.loads((DATA/'reels.json').read_text()),previous,now)
    tmp = OUTPUT.with_suffix('.tmp')
    tmp.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    tmp.replace(OUTPUT)
    print({k: len(result[k]['songs']) for k in ['top','new','reels']})
