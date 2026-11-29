// ng serve: /api goes to Spring. The Host header stays plataforma.localhost, so Spring picks this host's security chain.
const target = process.env.API_TARGET ?? 'http://localhost:8090';

export default {
  '/api': { target, changeOrigin: false, secure: false },
};
