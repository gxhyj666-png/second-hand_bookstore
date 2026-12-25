# 用户端 Web（H5）：Vite 构建静态资源 → Nginx 托管，/api 反代到后端
FROM node:24-alpine AS build
WORKDIR /app
# 国内网络：npm / pnpm 都走 npmmirror，否则 registry.npmjs.org 会慢到超时
ENV NPM_CONFIG_REGISTRY=https://registry.npmmirror.com
# pnpm 11 需要 Node >= 22.13（用了 node:sqlite），所以基础镜像用 24
RUN npm install -g pnpm@11.8.0

# 先只拷贝依赖清单，利用镜像层缓存
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile

COPY . .
RUN pnpm build

FROM nginx:1.27-alpine
COPY --from=build /app/dist /usr/share/nginx/html
# 三份配置：http、域名 https、IP 证书 https。启动时由 entrypoint 根据证书是否存在选一份写进 conf.d
COPY nginx.conf /etc/nginx/templates/http.conf
COPY nginx-https.conf /etc/nginx/templates/https.conf
COPY nginx-https-ip.conf /etc/nginx/templates/https-ip.conf
COPY docker-entrypoint.sh /docker-entrypoint-tl.sh
RUN chmod +x /docker-entrypoint-tl.sh
EXPOSE 80 443
CMD ["/docker-entrypoint-tl.sh"]
