-- Sky-Mon: tablas de la parte social. Ejecutar en el SSMS (como sa) una sola vez.
USE SkyMon;
GO
IF OBJECT_ID('dbo.SkyMonProfile') IS NULL CREATE TABLE dbo.SkyMonProfile (
    Name NVARCHAR(16) NOT NULL PRIMARY KEY,
    AccountLevel INT NOT NULL DEFAULT 0,
    Title NVARCHAR(40) NULL,
    Achievements NVARCHAR(MAX) NULL,          -- lista de logros (JSON)
    ArcadePoints INT NOT NULL DEFAULT 0,
    ArcadeWins INT NOT NULL DEFAULT 0,
    Coins INT NOT NULL DEFAULT 0,
    DigiId INT NULL, DigiLevel INT NULL,      -- su Digimon actual (para el mundillo)
    Updated DATETIME2 NULL);
IF COL_LENGTH('dbo.SkyMonProfile', 'Gift') IS NULL ALTER TABLE dbo.SkyMonProfile ADD Gift INT NOT NULL DEFAULT 0;   -- monedas regaladas a mano
IF COL_LENGTH('dbo.SkyMonProfile', 'Avatar') IS NULL ALTER TABLE dbo.SkyMonProfile ADD Avatar NVARCHAR(MAX) NULL;   -- foto de perfil
IF OBJECT_ID('dbo.SkyMonFriends') IS NULL CREATE TABLE dbo.SkyMonFriends (
    A NVARCHAR(16) NOT NULL, B NVARCHAR(16) NOT NULL,      -- A pidio amistad a B
    Accepted BIT NOT NULL DEFAULT 0, Created DATETIME2 NOT NULL,
    PRIMARY KEY (A, B));
IF OBJECT_ID('dbo.SkyMonGroups') IS NULL CREATE TABLE dbo.SkyMonGroups (
    Id INT IDENTITY PRIMARY KEY, Name NVARCHAR(24) NOT NULL UNIQUE, Owner NVARCHAR(16) NOT NULL, Created DATETIME2 NOT NULL);
IF OBJECT_ID('dbo.SkyMonGroupMembers') IS NULL CREATE TABLE dbo.SkyMonGroupMembers (
    GroupId INT NOT NULL, Name NVARCHAR(16) NOT NULL, PRIMARY KEY (GroupId, Name));
IF OBJECT_ID('dbo.SkyMonMessages') IS NULL CREATE TABLE dbo.SkyMonMessages (
    Id BIGINT IDENTITY PRIMARY KEY, GroupId INT NOT NULL, Sender NVARCHAR(16) NOT NULL,
    Kind TINYINT NOT NULL,                    -- 0 chat, 1 reto (lleva el codigo de sala), 2 emocion en el mundillo
    Target NVARCHAR(16) NULL, Body NVARCHAR(300) NOT NULL, Created DATETIME2 NOT NULL);
GO
GRANT SELECT, INSERT, UPDATE ON dbo.SkyMonProfile TO skymon;
GRANT SELECT, INSERT, UPDATE, DELETE ON dbo.SkyMonFriends TO skymon;
GRANT SELECT, INSERT, UPDATE, DELETE ON dbo.SkyMonGroups TO skymon;
GRANT SELECT, INSERT, DELETE ON dbo.SkyMonGroupMembers TO skymon;
GRANT SELECT, INSERT, DELETE ON dbo.SkyMonMessages TO skymon;
GO
