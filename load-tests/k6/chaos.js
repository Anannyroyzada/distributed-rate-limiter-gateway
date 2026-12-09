import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 100,
  duration: '60s',
  thresholds: {
    http_req_duration: ['p(99)<10'],
  },
};

export default function () {
  const res = http.get('http://localhost:8080/api/orders/1', { headers: { 'X-API-Key': 'demo-key' } });
  check(res, { 'allowed or rejected or 503': (r) => [200, 429, 503].includes(r.status) });
}
