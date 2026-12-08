import http from 'k6/http'
import { check } from 'k6'
import exec from 'k6/execution'

const origin = __ENV.BANK_JAVA_LOAD_ORIGIN || 'http://127.0.0.1:15173'
let token = __ENV.BANK_JAVA_LOAD_TOKEN
let refreshToken = __ENV.BANK_JAVA_LOAD_REFRESH_TOKEN
let refreshAt = Date.now() + (Number(__ENV.BANK_JAVA_LOAD_TOKEN_LIFETIME || 300) - 30) * 1000
const account = __ENV.BANK_JAVA_LOAD_ACCOUNT
if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin) || !token || !/^[0-9a-f-]{36}$/.test(account || '')) {
  throw new Error('Use a loopback bank-java instance, synthetic customer token and disposable account.')
}

export const options = {
  scenarios: {
    banking: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.BANK_JAVA_LOAD_RATE || 20),
      timeUnit: '1s',
      duration: __ENV.BANK_JAVA_LOAD_DURATION || '15m',
      preAllocatedVUs: Number(__ENV.BANK_JAVA_LOAD_VUS || 10),
      maxVUs: 50,
    },
  },
  thresholds: {
    'http_req_duration{operation:read}': ['p(95)<500'],
    'http_req_duration{operation:write}': ['p(95)<800'],
    http_req_failed: ['rate<0.01'],
    dropped_iterations: ['count==0'],
  },
}

export default function () {
  if (refreshToken && Date.now() >= refreshAt) {
    const response = http.post(origin + '/auth/realms/bank-java/protocol/openid-connect/token', {
      grant_type: 'refresh_token',
      client_id: 'bank-java-browser',
      client_secret: __ENV.BANK_JAVA_OIDC_CLIENT_SECRET,
      refresh_token: refreshToken,
    }, { tags: { operation: 'auth' }, redirects: 0 })
    if (response.status !== 200) throw new Error('The benchmark identity could not refresh its token.')
    const tokens = response.json()
    token = tokens.access_token
    refreshToken = tokens.refresh_token
    refreshAt = Date.now() + (tokens.expires_in - 30) * 1000
  }
  const path = origin + '/api/v1/accounts/' + account
  const headers = { Authorization: 'Bearer ' + token }
  if (exec.scenario.iterationInTest % 10 < 7) {
    check(http.get(path, { headers, tags: { operation: 'read' } }), { 'read returned 200': r => r.status === 200 })
    return
  }
  const reference = crypto.randomUUID()
  check(http.post(path + '/deposits', JSON.stringify({
    operationReference: reference, amount: '0.01', currency: 'MYR',
  }), {
    headers: { ...headers, 'Content-Type': 'application/json', 'Idempotency-Key': reference },
    tags: { operation: 'write' },
  }), { 'deposit returned 201': r => r.status === 201 })
}
