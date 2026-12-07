# Used to run the simulation online (for example on Render).
# Build stage: compile, run the tests and package the jar.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -B -q package

# Run stage: only the Java runtime and the jar. The host sets PORT.
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/elevator-sim.jar .
CMD ["java", "-jar", "elevator-sim.jar", "--online"]
