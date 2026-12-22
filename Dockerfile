FROM node:22-alpine AS frontend-build
WORKDIR /workspace/frontend
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-25 AS backend-build
WORKDIR /workspace
COPY app/pom.xml ./app/pom.xml
COPY app/.mvn/ ./app/.mvn/
COPY app/mvnw ./app/mvnw
COPY app/src/ ./app/src/
COPY --from=frontend-build /workspace/app/src/main/resources/static/ ./app/src/main/resources/static/
RUN mvn -f app/pom.xml -DskipTests package

FROM python:3.12-slim-bookworm AS transcriber-build
COPY transcriber/requirements.txt /tmp/transcriber-requirements.txt
RUN python -m venv /opt/transcriber \
    && /opt/transcriber/bin/pip install --no-cache-dir -r /tmp/transcriber-requirements.txt

FROM eclipse-temurin:25-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg libgomp1 \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --home-dir /app app
COPY --from=transcriber-build /usr/local/ /usr/local/
COPY --from=transcriber-build /opt/transcriber/ /opt/transcriber/
WORKDIR /app
COPY --from=backend-build /workspace/app/target/app-0.0.1-SNAPSHOT.jar ./app.jar
COPY transcriber/ ./transcriber/
RUN mkdir -p /data/jobs && chown -R app:app /app /data
USER app
ENV SERVER_ADDRESS=0.0.0.0 \
    APP_STORAGE_DIR=/data/jobs \
    FFMPEG=ffmpeg \
    FFPROBE=ffprobe \
    PYTHON=/opt/transcriber/bin/python \
    TRANSCRIBER_SCRIPT=/app/transcriber/transcribe.py
EXPOSE 8080
VOLUME ["/data/jobs"]
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
