FROM eclipse-temurin:21-jdk-alpine
WORKDIR /app
COPY SolarSimRelay.java .
EXPOSE 47620
# the panel only answers inside the container (localhost); on a cloud server, read `docker logs` instead
CMD ["java", "SolarSimRelay.java", "47620", "--no-browser", "--no-upnp"]
