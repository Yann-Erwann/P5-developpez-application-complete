FROM eclipse-temurin:21.0.13.1_2-jdk-noble@sha256:5f9489c60984e9715afba8e7da353e9d78d2a38c0517662f5cc29fc8094efe1f AS api-build
WORKDIR /build
COPY back/mvnw back/pom.xml ./
COPY back/.mvn/ .mvn/
COPY back/src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    sh mvnw -B -Daether.transport.http.requestTimeout=60000 -Dmaven.test.skip=true package

FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:897ec01ae1350622de0d5393a48a4ffffee8fe1609f248f4389578b919eaf9f5 AS api
WORKDIR /opt/mdd
COPY --from=api-build /build/target/*.jar app.jar
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/opt/mdd/app.jar"]

FROM node:22.23.5-bookworm-slim@sha256:be979e5523c76fa4d5ca4ebd3099078f220aa47ec39c48ad5b5df9314debd6eb AS web-build
WORKDIR /build
COPY front/package.json front/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm CYPRESS_INSTALL_BINARY=0 npm ci --no-audit --no-fund
COPY front/angular.json front/tsconfig.json front/tsconfig.app.json ./
COPY front/src/ src/
RUN npm run build -- --configuration production

FROM caddy:2.11.9-alpine@sha256:003a97808e781aa9f7e75cc2f43d34d461099031faf5e20faefb9f61126836f0 AS web
COPY docker/Caddyfile /etc/caddy/Caddyfile
COPY --from=web-build /build/dist/front/ /srv/mdd/
