# The tile server's image. Built by earth.py:
#   context "crate" = minecraft/elysium-tiles
#   MAKER = rust (that crate) or placeholder (placeholder.rs, fake tiles)
# syntax-free on purpose: no frontend download.
ARG MAKER=rust

FROM rust:1-trixie AS rust
WORKDIR /build
COPY --from=crate Cargo.toml Cargo.lock ./
COPY --from=crate src ./src
RUN --mount=type=secret,id=ca \
    if [ -f /run/secrets/ca ]; then export CARGO_HTTP_CAINFO=/run/secrets/ca; fi; \
    cargo build --release --locked && cp target/release/elysium-tiles /elysium-tiles

FROM rust:1-trixie AS placeholder
COPY placeholder.rs /
RUN rustc -O -o /elysium-tiles /placeholder.rs

FROM ${MAKER} AS chosen

# Has the CA certificates.
FROM buildpack-deps:trixie-curl
COPY --from=chosen /elysium-tiles /usr/local/bin/elysium-tiles
CMD ["elysium-tiles", "http", "--port", "8080", "--cache", "/tmp/cache"]
