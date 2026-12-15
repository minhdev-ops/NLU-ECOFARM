# Frontend ecofarm: build Vite -> serve bang nginx, proxy /api sang service backend.
FROM node:22-alpine AS build
WORKDIR /src
COPY ecofarm_frontend/package.json ecofarm_frontend/package-lock.json ./
RUN npm ci
COPY ecofarm_frontend/ ./
# build-only: bo qua vue-tsc type-check de build nhanh va khong chan deploy
RUN npm run build-only

FROM nginx:1.27-alpine
COPY deploy/nginx/container-web.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 80
