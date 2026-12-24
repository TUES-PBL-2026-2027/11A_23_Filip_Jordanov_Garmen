# The pages. nginx also sends /api requests to the backend, so the browser sees one address.
# Build it from the project folder: docker build -f docker/frontend/Dockerfile .
FROM nginx:1.30-alpine
COPY docker/frontend/nginx.conf /etc/nginx/nginx.conf
COPY src/main/resources/static /usr/share/nginx/html
# Not root. The nginx user exists in the official image.
USER nginx
EXPOSE 8080
