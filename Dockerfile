# syntax=docker/dockerfile:1
# Cross-compiled on the build machine for the target platform, without emulating it.
FROM --platform=$BUILDPLATFORM node:24-alpine@sha256:deb5d6677935319519001805859a80efb24b45a7e9e291f574809f3b938eba6f AS web
WORKDIR /web
RUN corepack enable
COPY web/package.json web/pnpm-lock.yaml web/pnpm-workspace.yam[l] web/.npmrc ./
RUN pnpm install --frozen-lockfile
COPY web .
COPY languages /languages
# The version that the web says is that of the server.
COPY Cargo.toml /
RUN pnpm build

FROM --platform=$BUILDPLATFORM tonistiigi/xx@sha256:40fe21f44bb8cddf1eb1226db190d0a984118f62ee02a91b77d99448d28264a6 AS xx

FROM --platform=$BUILDPLATFORM rust:1.100.1-alpine@sha256:1906bb6dd3d6de828a5b0707f06fb35c1f1de4e79c3bceb0193df54e7caa6d32 AS server
COPY --from=xx / /
RUN apk add --no-cache clang lld musl-dev file
ARG TARGETPLATFORM
# SQLite is written in C: it needs the library of the target processor.
RUN xx-apk add --no-cache musl-dev gcc
ENV RUSTUP_TOOLCHAIN=1.100.1
# With little memory: --build-arg CARGO_BUILD_JOBS=1
ARG CARGO_BUILD_JOBS
WORKDIR /keel
COPY Cargo.toml Cargo.lock ./
COPY crates crates
COPY languages languages
RUN --mount=type=cache,target=/usr/local/cargo/registry \
    --mount=type=cache,id=keel-$TARGETPLATFORM,target=/keel/target \
    xx-cargo build --release --locked --bin keel \
 && cp target/$(xx-cargo --print-target-triple)/release/keel /out \
 && xx-verify --static /out \
 && mkdir /data

FROM scratch
COPY --from=server /out /keel
COPY --from=web /web/dist /web
COPY --from=server --chown=10001:10001 /data /data
USER 10001:10001
ENV KEEL_DATA=/data KEEL_WEB=/web KEEL_PORT=8080
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s CMD ["/keel", "health"]
ENTRYPOINT ["/keel"]
