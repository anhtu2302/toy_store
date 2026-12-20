CREATE CONSTRAINT brand_code_unique IF NOT EXISTS
FOR (n:Brand) REQUIRE n.brandCode IS UNIQUE;

CREATE CONSTRAINT category_code_unique IF NOT EXISTS
FOR (n:Category) REQUIRE n.categoryCode IS UNIQUE;

CREATE CONSTRAINT toy_code_unique IF NOT EXISTS
FOR (n:Toy) REQUIRE n.toyCode IS UNIQUE;

CREATE CONSTRAINT customer_code_unique IF NOT EXISTS
FOR (n:Customer) REQUIRE n.userCode IS UNIQUE;
