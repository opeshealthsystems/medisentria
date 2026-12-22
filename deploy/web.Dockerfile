# Web app behind nginx: HTTPS, security headers, and /api passed to the application. Build inputs come from `npm run build`.
FROM nginx:1.29-alpine
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY apps/web/dist/ /usr/share/nginx/html/
