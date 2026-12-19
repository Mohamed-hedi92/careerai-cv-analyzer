# Frontend image: build with Node, serve with nginx. nginx also forwards
# /api to the backend, so the browser talks to one origin (no CORS).
# Build:  docker build -t careerai-frontend frontend

# ---- build stage ----
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# ---- runtime stage ----
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY nginx-app.conf /etc/nginx/snippets/careerai-app.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
