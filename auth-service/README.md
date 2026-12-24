# Auth Service JWT Access Tokens

The auth service issues 15-minute RS256 access tokens after successful password authentication. It does not validate bearer tokens; request authentication remains unchanged in this milestone.

## Local RSA key setup (PowerShell)

Install OpenSSL and run these commands in a PowerShell session. The files are placed in the system temporary directory rather than the repository:

```powershell
$keyDir = Join-Path $env:TEMP 'enterprise-auth-jwt'
New-Item -ItemType Directory -Force $keyDir | Out-Null
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $keyDir 'private.pem')
openssl pkey -in (Join-Path $keyDir 'private.pem') -outform DER -out (Join-Path $keyDir 'private.der')
openssl pkey -in (Join-Path $keyDir 'private.pem') -pubout -outform DER -out (Join-Path $keyDir 'public.der')
$env:JWT_PRIVATE_KEY_BASE64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes((Join-Path $keyDir 'private.der')))
$env:JWT_PUBLIC_KEY_BASE64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes((Join-Path $keyDir 'public.der')))
```

The private DER is PKCS#8 and the public DER is X.509 SubjectPublicKeyInfo. Keep the private key secret; do not put either key or the Base64 environment values in source control. Configure the same public key value in future verification services. Remove the temporary key directory when no longer needed:

```powershell
Remove-Item -Recurse -Force $keyDir
```

Optional settings are `JWT_ISSUER` (default `enterprise-order-management-auth`) and `JWT_AUDIENCE` (default `enterprise-order-management`). `JWT_ACCESS_TOKEN_TTL_SECONDS` defaults to `900` seconds (15 minutes) and must be a positive integer no greater than `86400` seconds (24 hours). Values outside this range fail Auth Service configuration validation and prevent startup. The service also refuses to start if the signing keys are missing, malformed, or mismatched.
