FROM node:24.23.0-bookworm-slim AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm ci --strict-peer-deps --engine-strict
COPY frontend/index.html frontend/tsconfig.json frontend/vite.config.ts ./
COPY frontend/src ./src
RUN npm run build

FROM caddy:2.11.4-alpine
COPY --from=build /app/dist /srv
COPY deploy/compose/Caddyfile /etc/caddy/Caddyfile
