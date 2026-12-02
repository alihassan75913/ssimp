# SSIMP

Smart Service Support and Issue Management Platform  
Ali Hassan  
COMP495

I'm building this website for my COMP495 project. Users can report IT problems and check their support tickets. Agents work on the requests, and admins manage accounts, categories, and saved troubleshooting tips.

## November 16 to 30

I added the next part of the agent workflow. Agents can now take an unassigned ticket, change its status, add notes, and save a solution. The ticket can move from New to In Progress, Resolved, and Closed. A solution is required before it can be marked as resolved or closed. I also fixed a database update error that was preventing the agent page from opening.

I added the admin pages for activating and deactivating user and agent accounts, adding or editing categories, and managing the saved troubleshooting steps. I checked that these pages were working.

The ticket form now has a Get AI suggestions button. It uses Ollama with the Llama 3.2 3B model running on my computer. The model uses the ticket title, category, description, and saved tips to suggest steps for the problem. The page labels these as AI suggestions, and users can switch back to the saved tips.

I tested this with a printer that would not connect to Wi-Fi. The AI returned suggestions about the wireless connection, although one step about checking the paper was less relevant. I also stopped Ollama to test what would happen without it. The saved tips appeared, and I could still submit the ticket and find it in My tickets.

## November 1 to 15

I worked on the support agent pages. Agents can now see tickets from all users in one list, with the newest tickets at the top. They can open a ticket to read the problem and check its category, priority, status, and dates.

I also fixed a problem with the home page. Agents were seeing buttons meant for users, and clicking them caused an access error. Each account now goes to the right page after logging in. Users see their own home page, and agents see the ticket queue. I added separate login pages for users, agents, and admins.

The application checks the account's role when a page is opened, even if someone types the address directly. At the end of this period, agents could read tickets but could not make changes to them yet.

## October 16 to 30

I added the ticket form and the pages for viewing tickets. Users can submit a request, see their own tickets, and open one to read the details and check its status. The tickets are saved in MySQL.

The form asks for a title, category, priority, and description. I also added a few troubleshooting tips for Internet, Email, Printer, and Account Access problems. These tips come from the database. The local AI part had not been added at that stage.

I tried submitting tickets with missing information to check that the form would catch it. I also used a second account to check that it couldn't see or open the first account's tickets.

## Next

Next, I'll finish checking the AI suggestions using different problems from all four categories. I'll record the response times and any advice that is unclear or does not fit the problem. I'll also finish the testing and writing my final report

## Running the project

The project uses Java 17, Spring Boot, MySQL 8.4, and HTML pages styled with CSS. Ollama runs the local AI model.

1. Download or clone the project.
2. For a fresh database, run [database/setup.sql](database/setup.sql), then apply [database/november-agent-workflow.sql](database/november-agent-workflow.sql) in MySQL Workbench using an administrator account. If the current ticket workflow already works, keep the existing database.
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

## Running the AI suggestions

Install [Ollama for Windows](https://ollama.com/download/windows). If it is already running in the system tray, quit it before starting it from PowerShell.

In one PowerShell window, run:

```powershell
$env:OLLAMA_NO_CLOUD = "1"
$env:OLLAMA_HOST = "127.0.0.1:11434"
ollama serve
```

Leave that window open. In another PowerShell window, download the model:

```powershell
ollama pull llama3.2:3b
```

Once the download finishes, start SSIMP using the commands above. Sign in with a user account, open Submit a ticket, fill in the title, category, and description, and click Get AI suggestions.

If Ollama is stopped or cannot return usable suggestions, the page shows the saved category tips. Ticket submission stays available.
