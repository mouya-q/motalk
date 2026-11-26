FROM gradle:8.13-jdk21 AS build
WORKDIR /src
COPY . .
RUN gradle --no-daemon installDist

FROM eclipse-temurin:21-jre
WORKDIR /opt/motalk
COPY --from=build /src/build/install/motalk-server/ ./
EXPOSE 8080
ENTRYPOINT ["/opt/motalk/bin/motalk-server"]
