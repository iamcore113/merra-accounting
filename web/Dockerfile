FROM node:24-alpine AS builder
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .

ARG NG_APP_BASE_URL
ARG NG_APP_HEALTH_URL
ARG NG_APP_API_VERSION

RUN npm run build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/dist/web/browser /usr/share/nginx/html
COPY docker-entrypoint.sh /docker-entrypoint.d/40-wait-for-backend.sh
RUN chmod +x /docker-entrypoint.d/40-wait-for-backend.sh

EXPOSE 80
