"""PostgreSQL de ensayo nuevo, ligado SOLO a 127.0.0.1, sin Docker ni sockets Unix.
No acepta una URL de producción ni reutiliza un directorio existente.
Los binarios vienen del paquete pgserver; pgcrypto debe estar instalado en ellos.
"""
from pathlib import Path
import atexit
import socket
import subprocess
import pgserver
import psutil

class PostgresLocal:
    def __init__(self, data, cleanup_mode='stop'):
        self.data=Path(data)
        if self.data.exists():
            raise RuntimeError('El directorio de ensayo debe ser nuevo')
        self.bin=Path(pgserver.__file__).parent/'pginstall/bin'
        subprocess.run([str(self.bin/'initdb'),'-D',str(data),'--auth=trust','--encoding=utf8','-U','postgres'],
                       capture_output=True,check=True)
        with socket.socket(socket.AF_INET,socket.SOCK_STREAM) as connection:
            connection.bind(('127.0.0.1',0));self.port=connection.getsockname()[1]
        with (self.data/'postgresql.conf').open('a') as config:
            config.write("\nlisten_addresses = '127.0.0.1'\nunix_socket_directories = ''\nport = "+str(self.port)+"\n")
        subprocess.run([str(self.bin/'pg_ctl'),'-D',str(data),'-l',str(self.data/'ensayo.log'),'-w','start'],
                       check=True,capture_output=True,timeout=20)
        self.started=True
        atexit.register(self.cleanup)
        pid=int((self.data/'postmaster.pid').read_text().splitlines()[0])
        escuchas=[c for c in psutil.Process(pid).net_connections(kind='inet') if c.status==psutil.CONN_LISTEN]
        if not escuchas or any(c.laddr.ip!='127.0.0.1' or c.laddr.port!=self.port for c in escuchas):
            self.cleanup()
            raise RuntimeError('No se confirmó el aislamiento de loopback; servidor detenido')
    def get_uri(self): return f'postgresql://postgres@127.0.0.1:{self.port}/postgres'
    def cleanup(self):
        if not self.started: return
        subprocess.run([str(self.bin/'pg_ctl'),'-D',str(self.data),'-w','stop'],check=True,capture_output=True,timeout=20)
        self.started=False
        # Conserva todos los archivos de ensayo para diagnóstico.
