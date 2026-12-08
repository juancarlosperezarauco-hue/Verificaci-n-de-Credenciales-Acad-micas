FROM node:24-alpine
WORKDIR /app
COPY package*.json ./
RUN npm ci --omit=dev && npm cache clean --force
COPY anchor.mjs server.mjs ./
USER node
EXPOSE 8011
CMD ["node", "server.mjs"]
