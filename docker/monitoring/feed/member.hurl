GET {{origin}}/api/csrf
HTTP 200
[Captures]
anonymous_csrf: jsonpath "$.token"

POST {{origin}}/api/session
Content-Type: application/json
X-CSRF-TOKEN: {{anonymous_csrf}}
{"identifier":"{{identifier}}","password":"{{password}}"}
HTTP 204

GET {{origin}}/api/feed?page=0&size=1
HTTP 200
[Asserts]
jsonpath "$.items" exists
jsonpath "$.page" == 0
jsonpath "$.size" == 1

GET {{origin}}/api/csrf
HTTP 200
[Captures]
member_csrf: jsonpath "$.token"

DELETE {{origin}}/api/session
X-CSRF-TOKEN: {{member_csrf}}
HTTP 204
