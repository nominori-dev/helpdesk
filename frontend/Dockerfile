# syntax=docker/dockerfile:1
# Admin frontend image: static SPA on unprivileged nginx (:8080), proxying /internal/api to the backend's internal port.

# Built on the build machine's platform: the static files are the same for every target platform.
FROM --platform=$BUILDPLATFORM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
ARG APP_VERSION=dev
ENV APP_VERSION=${APP_VERSION}
# Web SSH is deprecated (ADR-0009): its pages are left out unless built with --build-arg VITE_SSH_ENABLED=true.
ARG VITE_SSH_ENABLED=false
ENV VITE_SSH_ENABLED=${VITE_SSH_ENABLED}
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.29-alpine
ARG APP_VERSION=dev
LABEL org.opencontainers.image.title="Helpdesk admin frontend" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.source="https://github.com/nominori-dev/helpdesk"
# Rendered to conf.d at start with HELPDESK_BACKEND_URL (nginx image's envsubst templates).
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /app/dist /usr/share/nginx/html
ENV HELPDESK_BACKEND_URL=http://backend:8081
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --retries=3 CMD wget -qO /dev/null http://127.0.0.1:8080/healthz || exit 1
