FROM python:3.13-alpine
RUN apk upgrade --no-cache sqlite-libs \
    && python -m pip install --no-cache-dir paho-mqtt==2.1.0 \
    && python -m pip uninstall --yes pip \
    && rm -f /usr/local/lib/python3.13/ensurepip/_bundled/pip-*.whl
WORKDIR /simulator
COPY simulator.py .
CMD ["python", "-u", "simulator.py"]