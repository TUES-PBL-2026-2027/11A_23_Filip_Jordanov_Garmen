# Put Kinora online on AWS

A plan for late February to 8 June 2027. Nothing is created yet. Prices and rules were read on 24 December 2026; check them again before you start.

## The choice

**One Amazon Lightsail server with 4 GB of memory in Frankfurt (eu-central-1), with [k3s](https://k3s.io) as Kubernetes.** The price is fixed, and the same files in `k8s/` run there.

| Option | About per month | Why / why not |
|---|---|---|
| **Lightsail, 2 vCPUs, 4 GB** | **$24** | Fixed price with disk, public address, and traffic |
| EC2 `t3.medium` with 30 GB disk | $42 | Costs more, and it is not in the list of types for the Free plan |
| EC2 `c7i-flex.large` with 30 GB disk | $77 | In the Free plan list, but too expensive |
| EKS (Kubernetes run by AWS) | $73 before any server | The control plane alone costs $0.10 per hour |

## Expected cost

| Item | Per month | Source |
|---|---|---|
| Server, 4 GB, 80 GB disk, 4 TB traffic, public address | $24.00 | [Lightsail pricing](https://aws.amazon.com/lightsail/pricing/) |
| Snapshots (backup copies), about 20 GB at $0.05 | $1.00 | the same page; the size is a guess |
| **AWS total** | **about $25** | without tax |
| Domain name | about $1 to $2 | a guess; pay it yourself, see below |

From 20 February to 15 June is about 3.8 months, so **about $95**.

A new AWS account gets **$100 in credits**, and up to $100 more for [five small tasks](https://aws.amazon.com/blogs/aws/aws-free-tier-update-new-customers-can-get-started-and-explore-aws-with-up-to-200-in-credits/). $100 alone is very close to $95, so do at least two of the tasks ($20 each). Delete what a task creates.

The EC2 options use these numbers: a public address is $0.005 per hour ([AWS](https://aws.amazon.com/blogs/aws/new-aws-public-ipv4-address-charge-public-ip-insights/)). The server prices for Frankfurt ($0.048 and $0.097 per hour) and the disk price come from other websites, because the AWS price tables could not be read. Check them in the [AWS Pricing Calculator](https://calculator.aws) if you choose EC2.

## Before you start

- **Who owns the account.** It needs a payment card and a phone number. If you are under 18, ask a parent or teacher to own it. I did not find the minimum age on an AWS page.
- **When to create it.** In February, not earlier. The [Free plan](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier-plans.html) ends after 6 months **or when the credits are used up**. Then AWS closes the account and the app goes offline.
- **Free plan or Paid plan.** The Free plan cannot charge you. The Paid plan keeps the app online after the credits, and charges the card. Lightsail works with [both](https://aws.amazon.com/free/compute/lightsail/). Check in the console that the 4 GB size is offered to your plan.
- **Student credits.** [AWS Student Rewards](https://builder.aws.com/student-rewards) is for university students of 18 or older, and its credits are small ($10, then $20 more). Do not count on it. If the school gives AWS credits, ask the teacher what they allow, and if a server may run all the time.
- **The domain.** Choose it before the first user signs up. Passkeys and the icon on the home screen belong to one address. AWS credits [do not pay for a domain](https://aws.amazon.com/route53/pricing/) in Route 53. Any registrar works.

## Steps

### 1. Protect the account
Turn on multi-factor sign-in for the root user. In Billing, create a budget of $30 per month with an email alert. Never put AWS keys, passwords, or the server's `.env` in this repository.

### 2. Create the server
In Lightsail: region Frankfurt, Ubuntu 24.04, the $24 size with a public IPv4 address. Then:
- Create a static IP and attach it.
- Firewall: open only 80 and 443 to everybody, and 22 to your own address. Do not open 30080.
- Turn on automatic snapshots.
- Point the domain's `A` record to the static IP. Remove any IPv6 record, or open the IPv6 firewall too.

### 3. Install Kubernetes and HTTPS
```bash
sudo apt-get update && sudo apt-get -y upgrade && sudo apt-get -y install git caddy
curl -sfL https://get.k3s.io | sudo sh -s - --disable traefik --secrets-encryption
```
Give your user its own copy of the settings. `k8s/deploy.sh` expects the context name `kind-kinora`, so use that name:
```bash
mkdir -p ~/.kube && sudo cat /etc/rancher/k3s/k3s.yaml > ~/.kube/config && chmod 600 ~/.kube/config
export KUBECONFIG=~/.kube/config
kubectl config rename-context default kind-kinora
```
Put this in `/etc/caddy/Caddyfile`, with your domain. Caddy gets and renews the certificate itself. It also tells nginx the visitor's address, which the sign-in limit needs:
```
kinora.example.org {
    reverse_proxy 127.0.0.1:30080
}
```
```bash
sudo systemctl reload caddy
```

### 4. Create the secrets on the server
```bash
git clone https://github.com/TUES-PBL-2026-2027/11A_23_Filip_Jordanov_Garmen.git kinora && cd kinora
kubectl apply -f k8s/namespace.yaml
```
Write a file `~/kinora.env` with `chmod 600`. It stays outside the project folder:
```
DB_PASSWORD=   (openssl rand -hex 24)
ENCRYPTION_KEY=   (openssl rand -base64 32, or your old key if you move data)
DB_URL=jdbc:postgresql://database:5432/garmin
WEB_ADDRESSES=https://kinora.example.org
SERVER_SERVLET_SESSION_COOKIE_SECURE=true
```
```bash
kubectl -n kinora create secret generic kinora-secrets --from-env-file="$HOME/kinora.env"
```
`WEB_ADDRESSES` makes passkeys work on the domain. The last line sends the sign-in cookie only over HTTPS. Keep a copy of `ENCRYPTION_KEY` in a password manager: without it, the saved Garmin keys and routes cannot be read.

### 5. Let the server download the images
The pipeline puts the images in `ghcr.io/tues-pbl-2026-2027`. Either make the two packages public, or create a GitHub token that can only read packages and save it as the secret `registry`:
```bash
read -rs TOKEN
```
```bash
kubectl -n kinora create secret docker-registry registry --docker-server=ghcr.io --docker-username=YOUR_GITHUB_NAME --docker-password="$TOKEN"
```
The images are built for Intel and AMD processors, which Lightsail uses.

### 6. Install the app
Use the full commit id of a `main` version that passed the pipeline:
```bash
k8s/deploy.sh COMMIT_ID
```
To update later, run `git pull` and the same command. Do this by hand. Do **not** install a GitHub runner on this server: the repository is public, and [GitHub warns](https://docs.github.com/en/actions/reference/security/secure-use) that others can then run their code on it.

### 7. Move existing data (only if you want it)
On the old computer:
```bash
kubectl --context kind-kinora -n kinora exec statefulset/database -- pg_dump -U garmin -Fc garmin > kinora.dump
```
Copy the file to the server with `scp`, then:
```bash
kubectl -n kinora scale deployment/backend --replicas=0
kubectl -n kinora exec -i statefulset/database -- pg_restore -U garmin -d garmin --clean --if-exists < kinora.dump
kubectl -n kinora scale deployment/backend --replicas=2
```
The file has personal data. Delete the copies afterwards, and keep it out of the project folder.

### 8. Check it
- `https://your-domain` shows the welcome page with a valid certificate.
- Create an account, import a file, add a passkey.
- iPhone: open the address in Safari, then **Share → Add to Home Screen**. The installed app asks you to sign in once more.
- Laptop: in Chrome or Edge, use the install button in the address bar. In Safari on a Mac, **File → Add to Dock**.
- The app needs a connection. It saves no personal data for use without one.
- Restart the server once and check that the app and the data come back.

### 9. While it runs
Every week, look at the credit balance in Billing. Every month, run `sudo apt-get update && sudo apt-get -y upgrade`, and download a `pg_dump` copy (step 7).

### 10. After 8 June
Download a last copy of the database if you need it. Then delete the server, **the static IP, and the snapshots**, which cost money on their own. Check in Billing a few days later that nothing is left.

## Not tried yet
These steps have not been run on a real AWS server. Try steps 2 to 8 once in the first days, while there is time to fix problems.
