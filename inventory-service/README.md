<!-- db -->
# run PostgreSQL container
docker compose up -d inventory-db

<!-- service -->
# build the docker image
docker build -t luxeretail/inventory-service:1.0.0 .

# verify image build
docker images luxeretail/inventory-service

# run the container
docker run -d `
  --name luxeretail-inventory-service `
  -p 8082:8082 `
  --add-host=host.docker.internal:host-gateway `
  -e DB_URL="jdbc:postgresql://host.docker.internal:5433/luxeretail_inventory" `
  -e DB_USERNAME="inventory_user" `
  -e DB_PASSWORD="$((Get-Content .env | Where-Object { $_ -match '^DB_PASSWORD=' }) -replace '^DB_PASSWORD=', '')" `
  luxeretail/inventory-service:1.0.0

<!--  -->
.\mvnw.cmd spring-boot:run