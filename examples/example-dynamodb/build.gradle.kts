val dynamodbVersion : String by project
val dynamoDBLocalVersion : String by project

dependencies{
   // dependencies for the project in addition to parent project dependencies
   testImplementation("com.amazonaws:aws-java-sdk:$dynamodbVersion")
   testImplementation("com.amazonaws:aws-java-sdk-dynamodb:$dynamodbVersion")
   // Opt in explicitly after reviewing the DynamoDB Local License Agreement.
   testImplementation("com.amazonaws:DynamoDBLocal:$dynamoDBLocalVersion")
}

