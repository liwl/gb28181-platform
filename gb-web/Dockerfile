# 阶段 1: Node 20 构建 Vue 3 + TypeScript 静态产物
FROM node:20-alpine AS builder
WORKDIR /web
COPY package.json ./
RUN npm install --registry=https://registry.npmmirror.com
COPY . .
RUN npm run build

# 阶段 2: Nginx 静态托管与后端 API/WS 反向代理
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /web/dist /usr/share/nginx/html
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
