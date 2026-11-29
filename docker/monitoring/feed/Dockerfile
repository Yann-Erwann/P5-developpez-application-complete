FROM caddy:2.11.9-alpine@sha256:003a97808e781aa9f7e75cc2f43d34d461099031faf5e20faefb9f61126836f0 AS web
FROM ghcr.io/orange-opensource/hurl:8.1.0@sha256:f8aed33658ba793ed53c5a5b2e57cadd9ec9322c8b56c550652c1f4cbaa241c5
COPY --from=web /usr/bin/caddy /usr/bin/caddy
COPY member.hurl /etc/probe/member.hurl
USER 65534:65534
ENTRYPOINT ["/usr/bin/caddy", "file-server", "--listen", ":8000", "--root", "/state"]
