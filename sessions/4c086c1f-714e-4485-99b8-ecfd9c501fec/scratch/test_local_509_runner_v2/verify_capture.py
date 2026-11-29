#!/usr/bin/env python3
"""Offline evidence verifier; never connects to a device. Python 3.10+.
Use --private-capture to assert exact original capture identity. No pixel output.
This is a handoff research tool, not a replacement for the repo verification lane.
"""
import argparse, collections, hashlib, json, struct
from pathlib import Path
MAX_FRAME = 2 * 1024 * 1024
PRIVATE_SHA = 'f31a89d74346ec7f9d5e74970d454cd69c3a66759dff907d6150cfaeeb41358a'
MAGICS = {b'hoslmap\0':'map', b'hoslcac\0':'aux', b'hosltraj':'trajectory'}

def inspect(path):
    digest = hashlib.sha256()
    counts = collections.Counter()
    dims = collections.Counter()
    pads = collections.Counter()
    rasters = []
    pos = 0
    with path.open('rb') as stream:
        while True:
            hdr = stream.read(12)
            if not hdr: break
            if len(hdr) != 12: raise ValueError(f'truncated header: {pos}')
            magic, size = struct.unpack('<8sI', hdr)
            if magic not in MAGICS: raise ValueError(f'invalid magic: {pos}')
            if not 16 <= size <= MAX_FRAME: raise ValueError(f'invalid length: {pos}')
            body = stream.read(size-12)
            if len(body) != size-12: raise ValueError(f'truncated body: {pos}')
            frame = hdr+body
            if (sum(frame[:-4]) & 0xffffffff) != int.from_bytes(frame[-4:], 'little'):
                raise ValueError(f'checksum mismatch: {pos}')
            kind = MAGICS[magic]
            if kind == 'map':
                if size < 40: raise ValueError(f'short map: {pos}')
                w,h = struct.unpack_from('<II', frame, 28)
                if not (1 <= w <= 1024 and 1 <= h <= 1024 and w*h <= 1048576):
                    raise ValueError(f'dimensions: {pos}')
                end = 36+w*h
                if ((end+3)&~3)+4 != size or any(frame[end:-4]):
                    raise ValueError(f'layout/padding: {pos}')
                dims[f'{w}x{h}']+=1
                pads[size-4-end]+=1
                rasters.append({'offset':pos,'width':w,'height':h,'raster_sha256':hashlib.sha256(frame[36:end]).hexdigest()})
            elif kind == 'aux' and size != 20:
                raise ValueError(f'aux size: {pos}')
            elif kind == 'trajectory' and (size-16)%8:
                raise ValueError(f'trajectory size: {pos}')
            digest.update(frame)
            counts[kind]+=1
            pos+=size
    return {'bytes':pos,'sha256':digest.hexdigest(),'counts':dict(counts),'dimensions':dict(dims),'padding':dict(pads),'unique_rasters':len({m['raster_sha256'] for m in rasters}),'maps':rasters}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('input',type=Path)
    parser.add_argument('--private-capture',action='store_true')
    parser.add_argument('--json',type=Path,help='Optional private report output; do not commit capture-derived metadata without review')
    a=parser.parse_args()
    try:
        r=inspect(a.input)
        if not r['counts'].get('map'): raise ValueError('no map frames')
        if a.private_capture:
            assert r['sha256']==PRIVATE_SHA, 'capture hash mismatch'
            assert r['bytes']==4602152 and r['counts']=={'map':77,'aux':77,'trajectory':76}, 'capture count mismatch'
            assert r['dimensions']=={'278x213':28,'278x214':49} and r['unique_rasters']==73, 'capture raster mismatch'
        if a.json: a.json.write_text(json.dumps(r,indent=2)+'\n')
        print(json.dumps({k:v for k,v in r.items() if k!='maps'},indent=2))
        print('PASS — offline wire layout only; not hardware acceptance')
    except (ValueError,OSError,AssertionError) as e: parser.exit(1,f'FAIL: {e}\n')
if __name__=='__main__': main()
