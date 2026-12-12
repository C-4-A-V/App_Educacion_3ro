"""Preparación opcional del PostgreSQL de ensayo (Linux, sin privilegios root).
Compila la extensión OFICIAL para los binarios privados de pgserver. No arranca
Docker, no abre puertos y no toca una base existente. Requiere gcc/make/OpenSSL/zlib.
"""
import hashlib
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
import urllib.request
import pgserver

root=Path(pgserver.__file__).parent/'pginstall'
pgconfig=root/'bin/pg_config'
version=subprocess.check_output([str(pgconfig),'--version'],text=True).strip().split()[-1]
if not re.fullmatch(r'\d+\.\d+',version): raise RuntimeError('Versión de PostgreSQL inesperada')
if (root/'share/postgresql/extension/pgcrypto.control').exists():
    print('pgcrypto ya está instalado en los binarios de ensayo; no se modifica.');raise SystemExit(0)
base=f'https://ftp.postgresql.org/pub/source/v{version}/postgresql-{version}.tar.bz2'
with tempfile.TemporaryDirectory(prefix='mpaz-pgcrypto-') as tmp:
    archive=Path(tmp)/'fuente.tar.bz2'
    urllib.request.urlretrieve(base,archive)
    with urllib.request.urlopen(base+'.sha256',timeout=30) as response:
        expected=response.read().decode().split()[0]
    if hashlib.sha256(archive.read_bytes()).hexdigest()!=expected:
        raise RuntimeError('El checksum de la fuente oficial no coincide')
    with tarfile.open(archive) as source: source.extractall(tmp,filter='data')
    cwd=Path(tmp)/f'postgresql-{version}/contrib/pgcrypto'
    args=['make','USE_PGXS=1',f'PG_CONFIG={pgconfig}','SHLIB_LINK=-lcrypto -lssl -lz']
    subprocess.run(args+['-B','pgcrypto.so'],cwd=cwd,check=True)
    subprocess.run(args+['install'],cwd=cwd,check=True)
print('pgcrypto preparado exclusivamente en pgserver/pginstall.')
