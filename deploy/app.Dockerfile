# Application, migration and first-administrator image. Build inputs come from `gradle deployBundle` (no network needed here).
FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 --no-create-home medisentria
WORKDIR /srv
COPY build/deploy/ /srv/
USER 10001
EXPOSE 8080
CMD ["java", "-jar", "/srv/app.jar"]
