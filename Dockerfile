# syntax=docker/dockerfile:1
# Cross-compiled on the build machine for the target platform, without emulating it.
FROM --platform=$BUILDPLATFORM node:24-alpine AS web
WORKDIR /web
RUN corepack enable
COPY web/package.json web/pnpm-lock.yaml web/pnpm-workspace.yam[l] web/.npmrc ./
RUN pnpm install --frozen-lockfile
COPY web .
RUN pnpm build

FROM --platform=$BUILDPLATFORM tonistiigi/xx AS xx

FROM --platform=$BUILDPLATFORM rust:1.100.1-alpine AS server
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
