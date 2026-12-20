"""Configura la firma desde una computadora privada. Nunca imprime la clave."""
import argparse
import base64
import getpass
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

REPO = "github.com/cponce123com-create/tiki-tiki"
CERT = "TIKI_CERT_SHA256"


def gh(*args, value=None):
    return subprocess.run(["gh", *args, "--repo", REPO], input=value,
                          capture_output=True, check=True).stdout.decode().strip()


def setup(path, alias, create, offline):
    path = path.expanduser().resolve()
    if any((folder / ".git").exists() for folder in path.parents):
        sys.exit("Guarda la clave fuera de cualquier repositorio.")
    if create and path.exists():
        sys.exit("El archivo ya existe. Se conserva sin cambios.")
    if not create and not path.is_file():
        sys.exit("Falta el archivo. Usa --crear solo para una primera publicación.")
    if not offline:
        names = {s["name"] for s in json.loads(gh("secret","list","--json","name"))}
        variables = {v["name"]: v["value"] for v in json.loads(gh("variable","list","--json","name,value"))}
        if "TIKI_KEYSTORE_B64" in names:
            sys.exit("Ya hay un almacén configurado. No se reemplazó.")
        if create and CERT in variables:
            sys.exit("Ya existe una huella. Usa la clave original.")
    password = getpass.getpass("Contraseña del almacén (no se mostrará): ")
    if not password or (create and (len(password) < 16 or password != getpass.getpass("Repítela: "))):
        sys.exit("Se necesitan al menos 16 caracteres coincidentes para crear la clave.")
    def keytool(*args):
        return subprocess.run(["keytool", *args, "-keystore", str(path), "-alias", alias,
                               "-storepass:env", "LOCAL_TIKI_PASSWORD"],
                              env=dict(os.environ, LOCAL_TIKI_PASSWORD=password),
                              check=True, capture_output=True).stdout
    if create:
        os.umask(0o077)
        path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
        keytool("-genkeypair","-storetype","PKCS12","-keyalg","RSA","-keysize","3072",
                "-validity","10000","-dname","CN=Tiki-Tiki","-noprompt")
    keytool("-certreq","-keypass:env","LOCAL_TIKI_PASSWORD")
    digest = hashlib.sha256(keytool("-exportcert")).hexdigest()
    print("Archivo privado:", path)
    print("SHA-256 del certificado:", digest)
    if offline:
        return
    if variables.get(CERT, digest) != digest:
        sys.exit("La huella registrada es diferente. No se modificó GitHub.")
    data = base64.b64encode(path.read_bytes())
    if len(data) > 48000:
        sys.exit("El almacén es demasiado grande.")
    print("Conserva una copia privada de recuperación y la contraseña por separado.")
    if input(f"Escribe CONFIGURAR para enviar los secretos a {REPO}: ") != "CONFIGURAR":
        sys.exit("GitHub sin cambios.")
    gh("variable","set",CERT,value=digest.encode())
    for name, value in [("TIKI_KEY_ALIAS",alias.encode()),("TIKI_STORE_PASSWORD",password.encode()),
                        ("TIKI_KEYSTORE_B64",data)]:
        gh("secret","set",name,value=value)
    print("Configuración completa. Ejecuta Compilar APK en main.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--archivo",type=Path,default=Path.home()/".tiki-tiki"/"firma.p12")
    parser.add_argument("--alias",default="tiki")
    parser.add_argument("--crear",action="store_true")
    parser.add_argument("--local",action="store_true",help="Sin acceso a GitHub")
    options = parser.parse_args()
    try:
        setup(options.archivo,options.alias,options.crear,options.local)
    except (OSError,subprocess.CalledProcessError) as error:
        if isinstance(error,subprocess.CalledProcessError) and error.cmd[0] == "gh":
            sys.exit("Revisa gh auth status y los permisos del repositorio. Para reintentar usa el mismo archivo sin --crear.")
        sys.exit("Comprueba keytool, archivo, alias y contraseña. No borres tu clave.")
