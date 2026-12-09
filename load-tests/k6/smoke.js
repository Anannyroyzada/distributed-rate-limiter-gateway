import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  stages: [
    { duration: '30s', target: 1000 },
  ],
  thresholds: {
    http_req_duration: ['p(99)<5'],
  },
};

export default function () {
  const res = http.get('http://localhost:8080/api/orders/1', { headers: { 'X-API-Key': 'demo-key' } });
  check(res, { 'status is 200 or 429': (r) => r.status === 200 || r.status === 429 });
  sleep(0.001);
}
