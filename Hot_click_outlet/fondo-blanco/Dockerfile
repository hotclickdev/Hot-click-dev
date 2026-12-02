# Servicio interno "fondo blanco" (rembg). Imagen multi-arquitectura: en el Oracle A1 se construye arm64.
# Se construye solo con el perfil "fondo-blanco" de docker-compose.lightsail.yml.
#
# El modelo se descarga UNA vez al construir (con verificación md5 de rembg) y queda dentro de la imagen.
# En tiempo de ejecución no se baja nada: si falta el archivo, el servicio no arranca.
#
# Licencia del modelo: solo u2net (Apache-2.0). isnet-general-use únicamente con permiso escrito de los
# autores de DIS (DIS5K es no comercial). Nunca el modelo por defecto de rembg (no comercial).
FROM python:3.12-slim

ARG FONDO_MODELO=u2net

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    REMBG_HOME=/opt/rembg \
    NUMBA_CACHE_DIR=/tmp/numba \
    OMP_NUM_THREADS=1 \
    FONDO_MODELO=${FONDO_MODELO}

WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY servidor.py .
# Valida el nombre contra la lista permitida y hornea el modelo en la imagen.
RUN python -c "import os, servidor; m = servidor.modelo_configurado(os.environ['FONDO_MODELO']); \
from rembg import new_session; new_session(m); \
assert os.path.isfile(servidor.ruta_modelo(m, os.environ['REMBG_HOME'])), 'modelo no horneado'" \
    && chmod -R a+rX /opt/rembg

RUN useradd --system --uid 10001 --no-create-home fondo
USER fondo

EXPOSE 7000
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:7000/salud', timeout=4)" || exit 1

CMD ["python", "servidor.py"]
