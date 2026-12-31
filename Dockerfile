FROM node:22-bookworm-slim AS web
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/index.html frontend/index_style.css frontend/vite.config.js ./
COPY frontend/src ./src
RUN npm run build

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY backend/pom.xml backend/pom.xml
COPY backend/src backend/src
COPY --from=web /app/frontend/dist frontend/dist
RUN mvn -B -f backend/pom.xml package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/backend/target/competition-teams-1.0.0.jar app.jar
USER 10001
ENV SERVER_ADDRESS=0.0.0.0 \
    SERVER_SERVLET_SESSION_COOKIE_SECURE=true \
    CAMPUS_DEMO_ENABLED=false \
    CAMPUS_RECRUITMENTS_ENABLED=true \
    CAMPUS_AI_LOCAL_ENABLED=false \
    SPRING_DATASOURCE_URL="jdbc:h2:mem:preview;MODE=MySQL;DB_CLOSE_DELAY=-1" \
    SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=4 \
    SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE=1
EXPOSE 10000
CMD ["sh", "-c", "exec java -Xmx224m -XX:ActiveProcessorCount=2 -jar app.jar --server.port=${PORT:-10000}"]
