# Multi-stage Dockerfile for Frontend SPA (Nginx)
FROM node:24-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG VITE_API_BASE_URL=/api/v1
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
ARG VITE_MEDIA_PIPELINE_ENABLED=false
ENV VITE_MEDIA_PIPELINE_ENABLED=$VITE_MEDIA_PIPELINE_ENABLED
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
