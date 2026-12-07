<!--
  ============LICENSE_START=======================================================
   Copyright (C) 2026 OpenInfra Foundation Europe. All rights reserved.
  ================================================================================
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.

  SPDX-License-Identifier: Apache-2.0
  ============LICENSE_END=========================================================
-->
# SDNC demo certificates

The optional DMI stack (`onapDmiStack.enabled=true`) needs a certificate bundle
for SDNC. The bundle is not stored in this repository.

The bundle is `keys0.zip`. It holds demo certificates only. Do not use them
for a real deployment.

## Get the files

| User | Where to get the files |
|------|------------------------|
| General user | [SDNC Demo Certificates (keys0.zip) for the DMI Stack](https://lf-onap.atlassian.net/wiki/spaces/DW/pages/1480818691/SDNC+Demo+Certificates+keys0.zip+for+the+DMI+Stack) |
| Ericsson user | [SDNC Demo Certificates (keys0.zip) for the DMI Stack](https://eteamspace.ericsson.net/spaces/RERIC/pages/1105956782/SDNC+Demo+Certificates+keys0.zip+for+the+DMI+Stack) |

## Install the files

1. Download `keys0.zip` from the page for your user type.
2. Put `keys0.zip` in this directory (`cps-charts/config/sdnc/certs/`).
3. Make sure `certs.properties` is in the same directory.
4. Deploy the chart.

If `keys0.zip` is missing, Helm does not report an error. The SDNC pod gets an
empty keystore. The SDNC pod then cannot make TLS connections.

## Generate the files yourself

Use this guide only if you cannot download the files.

SDNC and the PNF simulator trust the same demo CA. The simulator files are in
`cps-charts/config/pnfsim/tls/`. A new SDNC bundle does not work with the old
simulator files. You must replace both sets of files.

You need `openssl` (version 1.1.1 or later) and `zip`. Use a bash shell.

### 1. Create the CA

```bash
mkdir demo-pki && cd demo-pki

openssl req -x509 -newkey rsa:2048 -nodes -days 3650 \
  -keyout ca.key -out ca.crt \
  -addext "basicConstraints=critical,CA:TRUE" \
  -subj "/C=IE/ST=Westmeath/L=Athlone/O=Nordix/CN=example CA/emailAddress=exampleca@localhost"
```

### 2. Create the client certificate (for SDNC)

```bash
openssl req -newkey rsa:2048 -nodes \
  -keyout client.key -out client.csr \
  -subj "/C=IE/ST=Westmeath/L=Athlone/O=Nordix/CN=example client/emailAddress=exampleclient@localhost"

printf "basicConstraints=CA:FALSE\nextendedKeyUsage=clientAuth\n" > client.ext

openssl x509 -req -in client.csr -CA ca.crt -CAkey ca.key -CAcreateserial \
  -days 3650 -extfile client.ext -out client.crt
```

### 3. Create the server certificate (for the PNF simulator)

```bash
openssl req -newkey rsa:2048 -nodes \
  -keyout server.key -out server.csr \
  -subj "/C=IE/ST=Westmeath/L=Athlone/O=Nordix/CN=example server/emailAddress=exampleserver@localhost"

printf "basicConstraints=CA:FALSE\nextendedKeyUsage=serverAuth\n" > server.ext

openssl x509 -req -in server.csr -CA ca.crt -CAkey ca.key -CAcreateserial \
  -days 3650 -extfile server.ext -out server.crt
```

### 4. Build the SDNC bundle

The zip must have a `keys0` folder with these three file names:

```bash
mkdir keys0
cp client.crt keys0/client.crt
cp client.key keys0/client.key
cp ca.crt     keys0/trustedCertificates.crt
zip -r keys0.zip keys0
```

### 5. Install the files

```bash
# From the repository root
cp keys0.zip   cps-charts/config/sdnc/certs/keys0.zip
cp ca.crt      cps-charts/config/pnfsim/tls/ca.pem
cp server.crt  cps-charts/config/pnfsim/tls/server_cert.pem
cp server.key  cps-charts/config/pnfsim/tls/server_key.pem
```

Do not change `certs.properties`.

### 6. Check the result

```bash
openssl verify -CAfile ca.crt client.crt server.crt
```

Both certificates must show `OK`.

### Notes

- The files in `cps-charts/config/pnfsim/tls/` are tracked by git. Do not
  commit your generated versions. To go back to the originals, run
  `git checkout -- cps-charts/config/pnfsim/tls`.
- A bundle that you download from the public page matches the original
  simulator files. Do not mix a downloaded bundle with generated simulator
  files.
- Keep `demo-pki/` private to your machine. Do not commit it.
- The certificates are valid for 10 years. Generate them again when they expire.

## Do not commit the file

Do not commit `keys0.zip`. The repository ignores it.
