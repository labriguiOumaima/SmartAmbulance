# Compilation du backend
FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /app

COPY backend/pom.xml .
COPY backend/src ./src

RUN mvn clean package -DskipTests

# Exécution du backend
FROM eclipse-temurin:17-jre-noble

WORKDIR /app

# Installation de SUMO 1.28.0
RUN apt-get update && apt-get install -y \
    python3-venv libgl1 libgomp1 \
    && python3 -m venv /opt/sumo \
    && /opt/sumo/bin/pip install --no-cache-dir eclipse-sumo==1.28.0 \
    && ln -s "$(/opt/sumo/bin/python -c 'import sumo; print(sumo.SUMO_HOME)')" /opt/sumo-home \
    && rm -rf /var/lib/apt/lists/*

ENV PATH="/opt/sumo/bin:${PATH}"
ENV SUMO_HOME=/opt/sumo-home
ENV SUMO_BINARY=sumo
ENV SUMO_DIRECTORY=/app/simulation



RUN apt-get update && apt-get install -y \
    libxrender1 \
    libxext6 \
    libx11-6 \
    libxi6 \
    libxft2 \
    libsm6 \
    libice6 \
    libfontconfig1 \
    libfreetype6 \
    libglu1-mesa \
    && rm -rf /var/lib/apt/lists/*
RUN apt-get update && apt-get install -y libatomic1 \
    && rm -rf /var/lib/apt/lists/*

    

RUN sumo --version

COPY --from=build /app/target/*.jar app.jar
COPY simulation /app/simulation

EXPOSE 8090

ENTRYPOINT ["java", "-jar", "app.jar"]