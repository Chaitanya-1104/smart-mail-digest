#!/bin/bash
# Add a new user to SmartMail Digest.
# Usage: ./scripts/add_user.sh "email@domain.com" "imap-password" "account-password"
#        ./scripts/add_user.sh  (interactive mode)

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

if [ ! -f "$SCRIPT_DIR/.env" ]; then
    echo "ERROR: .env not found at $SCRIPT_DIR/.env"; exit 1
fi

source "$SCRIPT_DIR/.env"

if [ -z "$AUTH_REGISTRATION_KEY" ]; then
    echo "ERROR: AUTH_REGISTRATION_KEY must be configured in .env"; exit 1
fi

# Interactive mode if arguments are missing
if [ -z "$1" ] || [ -z "$2" ] || [ -z "$3" ]; then
    echo "=== SmartMail Digest — Add User ==="
    echo ""
    read -p "Email address: " EMAIL
    if [ -z "$EMAIL" ]; then
        echo "ERROR: Email cannot be empty"; exit 1
    fi
    read -s -p "IMAP password: " PASSWORD
    echo ""
    if [ -z "$PASSWORD" ]; then
        echo "ERROR: Password cannot be empty"; exit 1
    fi
    read -s -p "Application login password (12+ characters): " ACCOUNT_PASSWORD
    echo ""
    if [ ${#ACCOUNT_PASSWORD} -lt 12 ]; then
        echo "ERROR: Login password must be at least 12 characters"; exit 1
    fi
else
    EMAIL="$1"
    PASSWORD="$2"
    ACCOUNT_PASSWORD="$3"
fi

if [ ${#ACCOUNT_PASSWORD} -lt 12 ]; then
    echo "ERROR: Login password must be at least 12 characters"; exit 1
fi

REQUEST_BODY=$(EMAIL="$EMAIL" IMAP_PASSWORD="$PASSWORD" ACCOUNT_PASSWORD="$ACCOUNT_PASSWORD" REGISTRATION_KEY="$AUTH_REGISTRATION_KEY" \
python3 -c 'import json,os; print(json.dumps({"email":os.environ["EMAIL"],"imapPassword":os.environ["IMAP_PASSWORD"],"password":os.environ["ACCOUNT_PASSWORD"],"registrationKey":os.environ["REGISTRATION_KEY"]}))')

RESPONSE=$(curl --fail --silent --show-error -X POST http://localhost:8080/api/auth/register \
    -H "Content-Type: application/json" \
    -d "$REQUEST_BODY") || {
    echo "ERROR: Registration failed. Check the app, invitation key, and whether the account already exists."
    exit 1
}

echo ""
echo "SUCCESS: User '$EMAIL' added/updated."
echo "The account can now sign in to the dashboard. The IMAP password is encrypted by the service."