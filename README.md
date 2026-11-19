# SSIMP

Smart Service Support and Issue Management Platform  
Ali Hassan  
COMP495

I'm building this website for my COMP495 project. It lets users report IT problems and check their support tickets. Users can register, log in, and log out.

## November 1 to 15

I worked on the support agent pages. Agents can now see tickets from all users in one list, with the newest tickets at the top. They can open a ticket to read the problem and check its category, priority, status, and dates.

I also fixed a problem with the home page. Agents were seeing buttons meant for users, and clicking them caused an access error. Each account now goes to the right page after logging in. Users see their own home page, and agents see the ticket queue. I added separate login pages for users, agents, and admins.

The application checks the account's role when a page is opened, even if someone types the address directly. At the moment, agents can read tickets but can't make changes to them yet.

## Next

Next, I'll add a way for agents to take a ticket, change its status, add notes, and write down the solution. After that, I'll work on the admin pages and use Ollama for the local AI suggestions.

## Running the project

The project uses Java 17, Spring Boot, Thymeleaf, and MySQL 8.4.

1. Download or clone the project.
2. Run [database/setup.sql](database/setup.sql) in MySQL Workbench using an administrator account.
3. If you're setting it up for the first time, create the database account below. Replace the password placeholder in Workbench with your own password.

```sql
CREATE USER 'ssimp_app'@'127.0.0.1'
    IDENTIFIED BY 'REPLACE_WITH_YOUR_OWN_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE
    ON ssimp.* TO 'ssimp_app'@'127.0.0.1';
```

My database uses port `3307`. The connection settings are in `src/main/resources/application.properties`.

Open PowerShell in the project folder where `pom.xml` is saved, and run:

```powershell
$ssimpCredential = Get-Credential -UserName "ssimp_app" -Message "Enter your SSIMP database password"
$env:SSIMP_DB_PASSWORD = $ssimpCredential.GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run
```

Enter the database password when asked. Once the app starts, open [localhost:8080/login](http://localhost:8080/login) to choose a login page. To create a user account, open [localhost:8080/register](http://localhost:8080/register). Use that account's email and password to log in.
