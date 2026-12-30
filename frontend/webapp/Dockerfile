FROM node:22-alpine AS build
WORKDIR /src
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build:app
FROM nginx:alpine
COPY --from=build /src/webapp/dist /usr/share/nginx/html/app
COPY webapp/nginx.conf /etc/nginx/conf.d/default.conf
