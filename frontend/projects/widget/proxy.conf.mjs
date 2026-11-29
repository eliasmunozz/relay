// ng serve: /api and the /ws socket go to Spring. The Host header stays widget.localhost, so Spring picks this host's security chain.
const target = process.env.API_TARGET ?? 'http://localhost:8090';

export default {
  '/api': { target, changeOrigin: false, secure: false },
  '/ws': { target, changeOrigin: false, secure: false, ws: true },
};
